package br.com.agendaia.server;

import br.com.agendaia.core.json.Json;
import br.com.agendaia.core.sync.SyncProtocol;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.Executors;

/**
 * Servidor de sincronização da agenda (HTTP + JSON, sem frameworks).
 *
 * <p>Cada usuário é identificado por um token secreto (mínimo de 16 caracteres) enviado em
 * {@code Authorization: Bearer <token>}. O servidor guarda apenas o hash SHA-256 do token, e os dados
 * de cada token ficam separados. Em produção, publique-o atrás de HTTPS.
 *
 * <p>Uso: {@code java -jar agenda-server.jar [porta] [arquivo.db]} ou variáveis {@code PORT} e {@code AGENDA_DB}.
 */
public final class SyncServer implements AutoCloseable {

    private static final int MAX_BODY_BYTES = 5 * 1024 * 1024;

    private final HttpServer http;
    private final ServerStore store;

    public SyncServer(int port, Path dbFile) throws IOException, SQLException {
        this.http = HttpServer.create(new InetSocketAddress(port), 0);
        try {
            this.store = new ServerStore(dbFile);
        } catch (SQLException e) {
            http.stop(0);
            throw e;
        }
        http.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        http.createContext(SyncProtocol.HEALTH_PATH, ex -> respond(ex, 200, Map.of("status", "ok")));
        http.createContext(SyncProtocol.SYNC_PATH, this::handleSync);
    }

    public SyncServer start() {
        http.start();
        return this;
    }

    public int port() {
        return http.getAddress().getPort();
    }

    private void handleSync(HttpExchange ex) throws IOException {
        try {
            if (!"POST".equals(ex.getRequestMethod())) {
                respond(ex, 405, Map.of("error", "use POST"));
                return;
            }
            String auth = ex.getRequestHeaders().getFirst("Authorization");
            String token = auth != null && auth.startsWith("Bearer ") ? auth.substring(7).strip() : "";
            if (token.length() < SyncProtocol.MIN_TOKEN_LENGTH) {
                respond(ex, 401, Map.of("error", "token ausente ou curto demais"));
                return;
            }
            byte[] body;
            try (InputStream in = ex.getRequestBody()) {
                body = in.readNBytes(MAX_BODY_BYTES + 1);
            }
            if (body.length > MAX_BODY_BYTES) {
                respond(ex, 413, Map.of("error", "requisição grande demais"));
                return;
            }
            SyncProtocol.Request request;
            try {
                request = Json.read(body, SyncProtocol.Request.class);
            } catch (RuntimeException e) {
                respond(ex, 400, Map.of("error", "JSON inválido"));
                return;
            }
            respond(ex, 200, store.sync(userKey(token), request));
        } catch (SQLException e) {
            System.err.println("[servidor] erro no banco: " + e.getMessage());
            respond(ex, 500, Map.of("error", "erro interno"));
        } finally {
            ex.close();
        }
    }

    private static String userKey(String token) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void respond(HttpExchange ex, int status, Object payload) throws IOException {
        byte[] json = Json.write(payload);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(status, json.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(json);
        }
    }

    @Override
    public void close() throws SQLException {
        http.stop(0);
        store.close();
    }

    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(args.length > 0 ? args[0] : System.getenv().getOrDefault("PORT", "8787"));
        Path db = Path.of(args.length > 1 ? args[1] : System.getenv().getOrDefault("AGENDA_DB", "agenda-server.db"));
        SyncServer server = new SyncServer(port, db).start();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                server.close();
            } catch (SQLException ignored) {
                // encerrando
            }
        }));
        System.out.println("Servidor de sincronização da Agenda IA ouvindo na porta " + server.port()
                + " (banco: " + db.toAbsolutePath() + ")");
    }
}
