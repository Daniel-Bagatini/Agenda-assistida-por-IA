package br.com.agendaia.desktop.ui;

import br.com.agendaia.core.assistant.ClaudeAssistant;
import br.com.agendaia.desktop.config.Settings;
import br.com.agendaia.desktop.system.AutoStart;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.stage.Window;

import java.security.SecureRandom;
import java.util.HexFormat;

/** Preferências: IA, sincronização online e comportamento do app. */
public final class SettingsDialog extends Dialog<Boolean> {

    public SettingsDialog(Window owner, Settings settings) {
        initOwner(owner);
        setTitle("Configurações");
        setHeaderText(null);
        getDialogPane().getStyleClass().add("settings-dialog");
        Theme.style(getDialogPane());
        ButtonType save = new ButtonType("Salvar", ButtonBar.ButtonData.OK_DONE);
        getDialogPane().getButtonTypes().addAll(save, ButtonType.CANCEL);
        getDialogPane().lookupButton(save).getStyleClass().add("accent");

        // IA
        CheckBox aiEnabled = new CheckBox("Usar IA online (Claude) para entender os pedidos");
        aiEnabled.setSelected(settings.aiEnabled());
        PasswordField apiKey = new PasswordField();
        apiKey.setText(settings.apiKey());
        apiKey.setPromptText("sk-ant-...  (vazio = usa ANTHROPIC_API_KEY do Windows)");
        ComboBox<String> model = new ComboBox<>(FXCollections.observableArrayList(
                ClaudeAssistant.DEFAULT_MODEL, "claude-sonnet-5-5", "claude-haiku-5-5"));
        model.setEditable(true);
        model.setValue(settings.model().isEmpty() ? ClaudeAssistant.DEFAULT_MODEL : settings.model());
        model.setMaxWidth(Double.MAX_VALUE);
        apiKey.disableProperty().bind(aiEnabled.selectedProperty().not());
        model.disableProperty().bind(aiEnabled.selectedProperty().not());

        // sincronização
        TextField syncUrl = new TextField(settings.syncUrl());
        syncUrl.setPromptText("https://seu-servidor.com  (vazio = só neste computador)");
        PasswordField token = new PasswordField();
        token.setText(settings.syncToken());
        token.setPromptText("mínimo de 16 caracteres");
        Button generate = new Button("Gerar");
        generate.setOnAction(e -> {
            byte[] bytes = new byte[18];
            new SecureRandom().nextBytes(bytes);
            token.setText(HexFormat.of().formatHex(bytes));
        });
        HBox.setHgrow(token, Priority.ALWAYS);
        HBox tokenRow = new HBox(8, token, generate);

        // app
        CheckBox autostart = new CheckBox("Iniciar com o Windows (minimizada na bandeja)");
        autostart.setSelected(settings.autostart());
        autostart.setDisable(!AutoStart.supported());
        ComboBox<String> theme = new ComboBox<>(FXCollections.observableArrayList("Claro", "Escuro"));
        theme.setValue(settings.theme() == Settings.Theme.DARK ? "Escuro" : "Claro");

        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(10);
        form.setPadding(new Insets(4));
        ColumnConstraints c0 = new ColumnConstraints();
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setHgrow(Priority.ALWAYS);
        form.getColumnConstraints().addAll(c0, c1);
        int r = 0;
        form.add(section("Assistente de IA"), 0, r++, 2, 1);
        form.add(aiEnabled, 0, r++, 2, 1);
        row(form, r++, "Chave da API", apiKey);
        row(form, r++, "Modelo", model);
        form.add(hint("Sem chave, sem internet ou se a IA falhar, o assistente offline é usado automaticamente."),
                0, r++, 2, 1);
        form.add(section("Sincronização online"), 0, r++, 2, 1);
        row(form, r++, "Servidor", syncUrl);
        row(form, r++, "Token da conta", tokenRow);
        form.add(hint("Use o mesmo servidor e token em todos os seus aparelhos. Sem internet, "
                + "tudo continua salvo aqui e é enviado quando a conexão voltar."), 0, r++, 2, 1);
        form.add(section("Aplicativo"), 0, r++, 2, 1);
        form.add(autostart, 0, r++, 2, 1);
        if (!AutoStart.supported()) {
            form.add(hint("Disponível na versão instalada (.exe)."), 0, r++, 2, 1);
        }
        row(form, r, "Tema", theme);
        getDialogPane().setContent(form);
        getDialogPane().setPrefWidth(560);

        setResultConverter(button -> {
            if (button != save) {
                return false;
            }
            settings.setAiEnabled(aiEnabled.isSelected());
            settings.setApiKey(apiKey.getText());
            settings.setModel(model.getEditor().getText());
            settings.setSyncUrl(syncUrl.getText());
            settings.setSyncToken(token.getText());
            settings.setAutostart(autostart.isSelected());
            settings.setTheme("Escuro".equals(theme.getValue()) ? Settings.Theme.DARK : Settings.Theme.LIGHT);
            settings.save();
            return true;
        });
    }

    private static Label section(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("form-section");
        return l;
    }

    private static Label hint(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("form-hint");
        l.setWrapText(true);
        return l;
    }

    private static void row(GridPane form, int row, String label, Node field) {
        Label l = new Label(label);
        l.getStyleClass().add("form-label");
        form.add(l, 0, row);
        form.add(field, 1, row);
    }
}
