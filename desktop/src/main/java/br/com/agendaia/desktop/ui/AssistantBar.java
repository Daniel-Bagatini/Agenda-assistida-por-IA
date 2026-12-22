package br.com.agendaia.desktop.ui;

import javafx.animation.FadeTransition;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Barra inferior onde o usuário escreve pedidos para o assistente ("Posso ajudar em algo?"). */
public final class AssistantBar extends VBox {

    private final TextField input = new TextField();
    private final Button send = new Button(null, new FontIcon(Feather.SEND));
    private final ProgressIndicator busy = new ProgressIndicator();
    private final Label reply = new Label();
    private final Label engine = new Label();
    private final List<String> history = new ArrayList<>();
    private int historyIndex;

    public AssistantBar(Consumer<String> onSubmit) {
        getStyleClass().add("assistant");
        setSpacing(10);

        reply.getStyleClass().add("reply-bubble");
        reply.setWrapText(true);
        reply.setGraphic(new FontIcon(Feather.MESSAGE_CIRCLE));
        reply.setManaged(false);
        reply.setVisible(false);
        reply.setMaxWidth(Double.MAX_VALUE);

        input.setPromptText("Posso ajudar em algo?  Ex.: \"marque reunião dia 25 às 14h com a empresa\"");
        input.getStyleClass().add("assistant-field");
        HBox.setHgrow(input, Priority.ALWAYS);

        engine.getStyleClass().add("engine-badge");

        busy.setPrefSize(22, 22);
        busy.setVisible(false);
        send.getStyleClass().addAll("accent", "send-button");
        send.setAccessibleText("Enviar");
        StackPane action = new StackPane(send, busy);

        Runnable submit = () -> {
            String text = input.getText() == null ? "" : input.getText().strip();
            if (!text.isEmpty() && !busy.isVisible()) {
                history.add(text);
                historyIndex = history.size();
                onSubmit.accept(text);
            }
        };
        send.setOnAction(e -> submit.run());
        input.setOnAction(e -> submit.run());
        input.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.UP && historyIndex > 0) {
                input.setText(history.get(--historyIndex));
                input.end();
            } else if (e.getCode() == KeyCode.DOWN && historyIndex < history.size()) {
                historyIndex++;
                input.setText(historyIndex < history.size() ? history.get(historyIndex) : "");
                input.end();
            }
        });

        HBox row = new HBox(10, input, engine, action);
        row.setAlignment(Pos.CENTER);
        row.getStyleClass().add("assistant-row");
        getChildren().addAll(reply, row);
    }

    public void setBusy(boolean value) {
        busy.setVisible(value);
        send.setVisible(!value);
        input.setDisable(value);
        if (!value) {
            input.requestFocus();
        }
    }

    public void clearInput() {
        input.clear();
    }

    public void focusInput() {
        input.requestFocus();
    }

    public void setEngine(String name, boolean online) {
        engine.setText(name);
        engine.setGraphic(new FontIcon(online ? Feather.ZAP : Feather.CPU));
        engine.getStyleClass().removeAll("online", "offline");
        engine.getStyleClass().add(online ? "online" : "offline");
    }

    public void showReply(String text, boolean error) {
        reply.setText(text);
        reply.getStyleClass().remove("error");
        if (error) {
            reply.getStyleClass().add("error");
        }
        reply.setManaged(true);
        reply.setVisible(true);
        FadeTransition fade = new FadeTransition(Duration.millis(220), reply);
        fade.setFromValue(0);
        fade.setToValue(1);
        fade.play();
    }
}
