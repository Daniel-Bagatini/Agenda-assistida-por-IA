package br.com.agendaia.desktop;

import br.com.agendaia.desktop.system.SingleInstance;
import javafx.application.Application;

/**
 * Ponto de entrada. Fica separado de {@link AgendaApp} para o JavaFX funcionar a partir do
 * classpath (jar comum e jpackage) sem precisar de module-path.
 *
 * <p>Argumento {@code --minimized}: inicia direto na bandeja (usado na inicialização do Windows).
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        if (!SingleInstance.acquire(AgendaApp::requestShow)) {
            return; // já estava aberta: a outra instância foi avisada para aparecer
        }
        Application.launch(AgendaApp.class, args);
    }
}
