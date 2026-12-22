package br.com.agendaia.desktop.system;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Garante uma única agenda aberta: se o usuário abrir de novo (ou o Windows iniciar uma segunda
 * cópia), a nova instância só pede para a primeira mostrar a janela e encerra.
 */
public final class SingleInstance {

    private static final int PORT = 47613;
    private static final String SHOW = "AGENDA_IA_SHOW";
    private static final String ACK = "OK";
    private static ServerSocket server;

    private SingleInstance() {
    }

    /**
     * @return {@code true} se esta é a primeira instância; {@code false} se outra já estava aberta
     *         (e foi avisada para aparecer)
     */
    public static boolean acquire(Runnable onShowRequest) {
        try {
            server = new ServerSocket(PORT, 5, InetAddress.getLoopbackAddress());
        } catch (IOException portBusy) {
            // se outro programa (que não a agenda) ocupa a porta, segue sem a trava de instância única
            return !notifyRunningInstance();
        }
        Thread.ofPlatform().name("agenda-single-instance").daemon().start(() -> {
            while (!server.isClosed()) {
                try (Socket client = server.accept(); InputStream in = client.getInputStream()) {
                    client.setSoTimeout(2000);
                    byte[] data = in.readNBytes(SHOW.length());
                    if (SHOW.equals(new String(data, StandardCharsets.US_ASCII))) {
                        client.getOutputStream().write(ACK.getBytes(StandardCharsets.US_ASCII));
                        onShowRequest.run();
                    }
                } catch (IOException ignored) {
                    // conexão inválida ou socket fechado
                }
            }
        });
        return true;
    }

    /** @return {@code true} se uma agenda respondeu na porta (confirmando com "OK"). */
    private static boolean notifyRunningInstance() {
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), PORT)) {
            socket.setSoTimeout(2000);
            OutputStream out = socket.getOutputStream();
            out.write(SHOW.getBytes(StandardCharsets.US_ASCII));
            out.flush();
            byte[] ack = socket.getInputStream().readNBytes(ACK.length());
            return ACK.equals(new String(ack, StandardCharsets.US_ASCII));
        } catch (IOException e) {
            return false;
        }
    }

    public static void release() {
        try {
            if (server != null) {
                server.close();
            }
        } catch (IOException ignored) {
            // encerrando
        }
    }
}
