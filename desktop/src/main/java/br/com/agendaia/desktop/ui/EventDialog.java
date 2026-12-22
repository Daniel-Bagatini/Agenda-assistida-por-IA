package br.com.agendaia.desktop.ui;

import br.com.agendaia.core.model.Event;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.stage.Window;
import javafx.util.StringConverter;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Janela para criar ou editar um compromisso manualmente. */
public final class EventDialog extends Dialog<EventDialog.Result> {

    /** O que o usuário decidiu na janela. */
    public sealed interface Result permits Save, Delete {
    }

    public record Save(Event event) implements Result {
    }

    public record Delete(Event event) implements Result {
    }

    private static final Pattern TIME = Pattern.compile("^\\s*(\\d{1,2})\\s*(?:[:h]\\s*(\\d{2})?)?\\s*h?\\s*$");
    private static final List<Integer> REMINDERS = Arrays.asList(null, 0, 5, 10, 15, 30, 60, 120, 1440);

    private final TextField title = new TextField();
    private final DatePicker date = new DatePicker();
    private final CheckBox allDay = new CheckBox("Dia inteiro");
    private final ComboBox<String> start = timeBox();
    private final ComboBox<String> end = timeBox();
    private final TextField location = new TextField();
    private final TextArea description = new TextArea();
    private final ComboBox<Integer> reminder = new ComboBox<>(FXCollections.observableArrayList(REMINDERS));
    private final Label error = new Label();

    public EventDialog(Window owner, Event existing, LocalDate defaultDate) {
        initOwner(owner);
        setTitle(existing == null ? "Novo compromisso" : "Editar compromisso");
        setHeaderText(null);
        getDialogPane().getStyleClass().add("event-dialog");
        Theme.style(getDialogPane());

        ButtonType save = new ButtonType("Salvar", ButtonBar.ButtonData.OK_DONE);
        ButtonType delete = new ButtonType("Excluir", ButtonBar.ButtonData.LEFT);
        getDialogPane().getButtonTypes().addAll(save, ButtonType.CANCEL);
        if (existing != null) {
            getDialogPane().getButtonTypes().add(delete);
            getDialogPane().lookupButton(delete).getStyleClass().add("danger");
        }
        getDialogPane().lookupButton(save).getStyleClass().add("accent");

        title.setPromptText("Ex.: Reunião com a empresa");
        location.setPromptText("Opcional");
        description.setPromptText("Observações (opcional)");
        description.setPrefRowCount(3);
        description.setWrapText(true);
        reminder.setConverter(new StringConverter<>() {
            @Override
            public String toString(Integer m) {
                if (m == null) {
                    return "Sem lembrete";
                }
                if (m == 0) {
                    return "Na hora";
                }
                if (m >= 1440) {
                    return "1 dia antes";
                }
                if (m >= 60) {
                    return (m / 60) + " h antes";
                }
                return m + " min antes";
            }

            @Override
            public Integer fromString(String s) {
                return null;
            }
        });
        start.disableProperty().bind(allDay.selectedProperty());
        end.disableProperty().bind(allDay.selectedProperty());
        reminder.disableProperty().bind(allDay.selectedProperty());
        error.getStyleClass().add("form-error");

        if (existing != null) {
            title.setText(existing.title());
            date.setValue(existing.date());
            allDay.setSelected(existing.allDay());
            start.setValue(existing.startTime() == null ? null : existing.startTime().toString());
            end.setValue(existing.endTime() == null ? null : existing.endTime().toString());
            location.setText(existing.location());
            description.setText(existing.description());
            reminder.setValue(existing.reminderMinutes());
        } else {
            date.setValue(defaultDate);
            LocalTime next = LocalTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0);
            start.setValue(next.toString());
            reminder.setValue(Event.DEFAULT_REMINDER_MINUTES);
        }

        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(10);
        form.setPadding(new Insets(8, 4, 4, 4));
        ColumnConstraints labels = new ColumnConstraints();
        ColumnConstraints fields = new ColumnConstraints();
        fields.setHgrow(Priority.ALWAYS);
        form.getColumnConstraints().addAll(labels, fields);
        HBox times = new HBox(8, start, new Label("até"), end, allDay);
        times.setAlignment(Pos.CENTER_LEFT);
        addRow(form, 0, "Título", title);
        addRow(form, 1, "Data", date);
        addRow(form, 2, "Horário", times);
        addRow(form, 3, "Local", location);
        addRow(form, 4, "Lembrete", reminder);
        addRow(form, 5, "Notas", description);
        form.add(error, 1, 6);
        getDialogPane().setContent(form);
        getDialogPane().setPrefWidth(520);

        getDialogPane().lookupButton(save).addEventFilter(ActionEvent.ACTION, ev -> {
            if (build(existing).isEmpty()) {
                ev.consume();
            }
        });
        setResultConverter(button -> {
            if (button == save) {
                return build(existing).map(Save::new).orElse(null);
            }
            if (button == delete) {
                return new Delete(existing);
            }
            return null;
        });
        Platform.runLater(title::requestFocus);
    }

    private static void addRow(GridPane form, int row, String label, Node field) {
        Label l = new Label(label);
        l.getStyleClass().add("form-label");
        form.add(l, 0, row);
        form.add(field, 1, row);
    }

    private Optional<Event> build(Event existing) {
        String t = title.getText() == null ? "" : title.getText().strip();
        if (t.isEmpty()) {
            return fail("Informe um título.");
        }
        if (date.getValue() == null) {
            return fail("Escolha uma data.");
        }
        LocalTime s = null;
        LocalTime e = null;
        if (!allDay.isSelected()) {
            s = parseTime(start.getEditor().getText());
            if (s == null) {
                return fail("Horário de início inválido (use 14:30, por exemplo).");
            }
            String endText = end.getEditor().getText();
            if (endText != null && !endText.isBlank()) {
                e = parseTime(endText);
                if (e == null || !e.isAfter(s)) {
                    return fail("O término deve ser depois do início.");
                }
            }
        }
        Integer r = allDay.isSelected() ? null : reminder.getValue();
        error.setText("");
        Event result = existing == null
                ? new Event(UUID.randomUUID().toString(), t, description.getText(), location.getText(),
                date.getValue(), s, e, r, System.currentTimeMillis(), false)
                : existing.withDetails(t, date.getValue(), s, e, location.getText(), description.getText(), r);
        return Optional.of(result);
    }

    private Optional<Event> fail(String message) {
        error.setText(message);
        return Optional.empty();
    }

    static LocalTime parseTime(String text) {
        if (text == null) {
            return null;
        }
        Matcher m = TIME.matcher(text);
        if (!m.matches()) {
            return null;
        }
        int h = Integer.parseInt(m.group(1));
        int min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        return h < 24 && min < 60 ? LocalTime.of(h, min) : null;
    }

    private static ComboBox<String> timeBox() {
        List<String> options = new ArrayList<>();
        for (int i = 0; i < 48; i++) {
            options.add(LocalTime.of(i / 2, (i % 2) * 30).toString());
        }
        ComboBox<String> box = new ComboBox<>(FXCollections.observableArrayList(options));
        box.setEditable(true);
        box.setPrefWidth(100);
        box.setVisibleRowCount(8);
        return box;
    }
}
