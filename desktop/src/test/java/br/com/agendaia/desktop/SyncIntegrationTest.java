package br.com.agendaia.desktop;

import br.com.agendaia.core.model.Event;
import br.com.agendaia.desktop.data.EventRepository;
import br.com.agendaia.desktop.sync.SyncService;
import br.com.agendaia.desktop.sync.SyncService.State;
import br.com.agendaia.server.SyncServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.ServerSocket;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Dois "computadores" sincronizando pelo servidor, inclusive passando por um período sem conexão. */
class SyncIntegrationTest {

    private static final String TOKEN = "token-de-teste-1234567890";
    private static final LocalDate DAY = LocalDate.of(2026, 12, 25);

    @Test
    void sincronizaEntreAparelhosEToleraFicarOffline(@TempDir Path dir) throws Exception {
        try (EventRepository pc1 = new EventRepository(dir.resolve("pc1.db"));
             EventRepository pc2 = new EventRepository(dir.resolve("pc2.db"))) {

            // 1) sem servidor: o evento fica salvo localmente como pendente
            int port;
            try (ServerSocket free = new ServerSocket(0)) {
                port = free.getLocalPort();
            }
            String url = "http://127.0.0.1:" + port;
            SyncService sync1 = new SyncService(pc1, () -> new SyncService.Target(url, TOKEN));
            SyncService sync2 = new SyncService(pc2, () -> new SyncService.Target(url, TOKEN));

            Event reuniao = Event.create("Reunião com a empresa", DAY, LocalTime.of(14, 0), null, null, null);
            pc1.save(reuniao);
            assertEquals(State.OFFLINE, sync1.syncNow().state());
            assertEquals(1, pc1.pendingChanges().size());

            // 2) conexão volta: envia o pendente e o outro computador recebe
            try (SyncServer server = new SyncServer(port, dir.resolve("server.db")).start()) {
                assertEquals(State.SYNCED, sync1.syncNow().state());
                assertTrue(pc1.pendingChanges().isEmpty());
                assertEquals(State.SYNCED, sync2.syncNow().state());
                assertEquals("Reunião com a empresa", pc2.between(DAY, DAY).getFirst().title());

                // 3) exclusão no segundo computador chega ao primeiro
                Thread.sleep(2);
                pc2.save(pc2.find(reuniao.id()).orElseThrow().markDeleted());
                sync2.syncNow();
                sync1.syncNow();
                assertTrue(pc1.between(DAY, DAY).isEmpty());

                // 4) outro token = outra conta, sem acesso aos dados
                try (EventRepository estranho = new EventRepository(dir.resolve("outro.db"))) {
                    SyncService syncOutro = new SyncService(estranho,
                            () -> new SyncService.Target(url, "outro-token-qualquer-123"));
                    syncOutro.syncNow();
                    assertTrue(estranho.pendingChanges().isEmpty());
                    assertTrue(estranho.find(reuniao.id()).isEmpty());
                }
            }
        }
    }
}
