package br.com.agendaia.core.sync;

import br.com.agendaia.core.model.Event;

import java.util.List;

/**
 * Protocolo de sincronização (HTTP + JSON) entre aparelhos e o servidor.
 *
 * <p>Funcionamento: o cliente envia as alterações locais ainda não enviadas e o último cursor que
 * recebeu. O servidor aplica cada alteração com "a última escrita vence" (comparando
 * {@link Event#updatedAt()}) e devolve tudo o que mudou depois daquele cursor, junto com o novo cursor.
 */
public final class SyncProtocol {

    public static final String SYNC_PATH = "/api/v1/sync";
    public static final String HEALTH_PATH = "/api/v1/health";
    /** Tamanho mínimo do token que identifica a conta do usuário no servidor. */
    public static final int MIN_TOKEN_LENGTH = 16;

    private SyncProtocol() {
    }

    public record Request(long since, List<Event> changes) {
        public Request {
            changes = changes == null ? List.of() : List.copyOf(changes);
        }
    }

    public record Response(long cursor, List<Event> changes) {
        public Response {
            changes = changes == null ? List.of() : List.copyOf(changes);
        }
    }
}
