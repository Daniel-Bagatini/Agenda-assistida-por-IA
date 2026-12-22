package br.com.agendaia.desktop.system;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Inicia a agenda junto com o Windows, minimizada na bandeja, via
 * {@code HKCU\Software\Microsoft\Windows\CurrentVersion\Run} (não precisa de administrador).
 *
 * <p>Só funciona no app instalado/empacotado pelo jpackage, que informa o caminho do .exe na
 * propriedade {@code jpackage.app-path}.
 */
public final class AutoStart {

    private static final String RUN_KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run";
    private static final String VALUE_NAME = "AgendaIA";
    public static final String MINIMIZED_ARG = "--minimized";

    private AutoStart() {
    }

    /** Caminho do .exe quando o app roda empacotado; {@code null} em desenvolvimento. */
    public static String executablePath() {
        String path = System.getProperty("jpackage.app-path");
        return path == null || path.isBlank() ? null : path;
    }

    public static boolean supported() {
        return executablePath() != null && System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    /** Liga ou desliga a inicialização automática. Retorna {@code false} se não foi possível. */
    public static boolean apply(boolean enabled) {
        if (!supported()) {
            return false;
        }
        List<String> command = enabled
                ? List.of("reg", "add", RUN_KEY, "/v", VALUE_NAME, "/t", "REG_SZ",
                "/d", "\"" + executablePath() + "\" " + MINIMIZED_ARG, "/f")
                : List.of("reg", "delete", RUN_KEY, "/v", VALUE_NAME, "/f");
        try {
            Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            return p.waitFor(10, TimeUnit.SECONDS) && (p.exitValue() == 0 || !enabled);
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
