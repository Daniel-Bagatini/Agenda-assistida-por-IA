package br.com.agendaia.desktop.ui;

import javafx.scene.Parent;

import java.util.Objects;

/** Aplica a folha de estilo do app (e a variante escura) a janelas e diálogos. */
public final class Theme {

    private static final String CSS = Objects.requireNonNull(
            Theme.class.getResource("/br/com/agendaia/desktop/app.css")).toExternalForm();
    private static volatile boolean dark;

    private Theme() {
    }

    public static void setDark(boolean value) {
        dark = value;
    }

    public static void style(Parent root) {
        if (!root.getStylesheets().contains(CSS)) {
            root.getStylesheets().add(CSS);
        }
        root.getStyleClass().remove("dark");
        if (dark) {
            root.getStyleClass().add("dark");
        }
    }
}
