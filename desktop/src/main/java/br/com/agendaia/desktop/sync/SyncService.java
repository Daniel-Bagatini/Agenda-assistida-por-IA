package br.com.agendaia.desktop.sync;

import br.com.agendaia.core.assistant.TextUtil;
import br.com.agendaia.core.json.Json;
import br.com.agendaia.core.model.Event;
import br.com.agendaia.core.sync.SyncProtocol;
import br.com.agendaia.desktop.data.EventRepository;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Sincroniza o banco local com o servidor: envia as alterações pendentes e baixa as novas.
 *
 * <p>Roda a cada minuto e logo após cada alteração local. Sem internet, os dados continuam salvos
 * localmente como pendentes e são enviados na próxima tentativa bem-sucedida.
 */
public final class SyncService implements AutoCloseable {

    public enum State { DISABLED, SYNCING, SYNCED, OFFLINE, ERROR }

    public record Status(State state, String message) {
    }

    /** Endereço do servidor e token da conta. */
    public record Target(String url, String token) {
        boolean configured() {
            return url != null && !url.isBlank() && token != null && token.length() >= SyncProtocol.MIN_TOKEN_LENGTH;
        }
    }

    private static final Duration PERIOD = Duration.ofSeconds(60);
    private static final Duration DEBOUNCE = Duration.ofSeconds(2);

    private final EventRepository repository;
    private final Supplier<Target> target;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("agenda-sync").daemon().factory());
    private volatile Consumer<Status> statusListener = s -> { };
    private volatile Status status = new Status(State.DISABLED, "Sincronização desativada");
    private final Object scheduleLock = new Object();
    private ScheduledFuture<?> pending;

    public SyncService(EventRepository repository, Supplier<Target> target) {
        this.repository = repository;
        this.target = target;
    }

    public void setStatusListener(Consumer<Status> listener) {
        this.statusListener = listener;
        listener.accept(status);
    }

    public Status status() {
        return status;
    }

    /** Começa a sincronizar periodicamente. */
    public void start() {
        scheduler.scheduleWithFixedDelay(this::syncQuietly, 0, PERIOD.toSeconds(), TimeUnit.SECONDS);
    }

    /** Pede uma sincronização em breve (agrupa várias alterações seguidas em um único envio). */
    public void requestSync() {
        synchronized (scheduleLock) { // trava separada: não bloqueia a interface durante um envio
            if (pending != null) {
                pending.cancel(false);
            }
            pending = scheduler.schedule(this::syncQuietly, DEBOUNCE.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    private void syncQuietly() {
        try {
            syncNow();
        } catch (RuntimeException e) {
            update(State.ERROR, "Erro na sincronização: " + e.getMessage());
        }
    }

    /** Executa uma sincronização agora, na thread atual. */
    public synchronized Status syncNow() {
        Target t = target.get();
        if (t == null || !t.configured()) {
            return update(State.DISABLED, "Somente local (sincronização desativada)");
        }
        update(State.SYNCING, "Sincronizando…");
        List<Event> outgoing = repository.pendingChanges();
        SyncProtocol.Request body = new SyncProtocol.Request(repository.syncCursor(), outgoing);
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(stripSlash(t.url()) + SyncProtocol.SYNC_PATH))
                    .timeout(Duration.ofSeconds(20))
                    .header("Authorization", "Bearer " + t.token())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(Json.write(body)))
                    .build();
            HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) {
                return update(State.ERROR, "Servidor respondeu " + response.statusCode()
                        + (response.statusCode() == 401 ? " (token inválido)" : ""));
            }
            SyncProtocol.Response result = Json.read(response.body(), SyncProtocol.Response.class);
            repository.markSynced(outgoing);
            repository.applyRemote(result.changes());
            repository.setSyncCursor(result.cursor());
            return update(State.SYNCED, "Sincronizado às " + TextUtil.time(LocalTime.now()));
        } catch (IOException e) {
            return update(State.OFFLINE, "Sem conexão. " + pendingText() + "As alterações ficam salvas no computador.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return update(State.OFFLINE, "Sincronização interrompida");
        } catch (IllegalArgumentException e) {
            return update(State.ERROR, "Endereço do servidor inválido");
        }
    }

    private String pendingText() {
        int n = repository.pendingChanges().size();
        return n == 0 ? "" : n + (n == 1 ? " alteração pendente. " : " alterações pendentes. ");
    }

    private Status update(State state, String message) {
        status = new Status(state, message);
        statusListener.accept(status);
        return status;
    }

    private static String stripSlash(String url) {
        String u = url.strip();
        return u.endsWith("/") ? u.substring(0, u.length() - 1) : u;
    }

    @Override
    public void close() {
        scheduler.shutdownNow();
    }
}
