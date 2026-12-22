package br.com.agendaia.desktop.ui;

import br.com.agendaia.core.assistant.TextUtil;
import br.com.agendaia.core.model.Event;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Consumer;

/** Painel lateral com os compromissos do dia selecionado. */
public final class DayView extends VBox {

    private static final DateTimeFormatter WEEKDAY = DateTimeFormatter.ofPattern("EEEE", TextUtil.PT_BR);
    private static final DateTimeFormatter FULL_DATE = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", TextUtil.PT_BR);

    private final Label weekday = new Label();
    private final Label fullDate = new Label();
    private final VBox list = new VBox(10);
    private final Consumer<Event> onOpen;
    private final Consumer<Event> onDelete;

    public DayView(Runnable onNew, Consumer<Event> onOpen, Consumer<Event> onDelete) {
        this.onOpen = onOpen;
        this.onDelete = onDelete;
        getStyleClass().addAll("card", "day-view");
        setSpacing(14);

        weekday.getStyleClass().add("day-title");
        fullDate.getStyleClass().add("day-subtitle");
        Button add = new Button("Novo", new FontIcon(Feather.PLUS));
        add.getStyleClass().addAll("accent", "new-button");
        add.setOnAction(e -> onNew.run());
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(new VBox(2, weekday, fullDate), spacer, add);
        header.setAlignment(Pos.CENTER_LEFT);

        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("events-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        getChildren().addAll(header, scroll);
    }

    public void show(LocalDate date, List<Event> events) {
        weekday.setText(TextUtil.capitalize(WEEKDAY.format(date)));
        fullDate.setText(FULL_DATE.format(date) + (date.equals(LocalDate.now()) ? " · hoje" : ""));
        list.getChildren().clear();
        if (events.isEmpty()) {
            list.getChildren().add(emptyState());
            return;
        }
        for (Event e : events) {
            list.getChildren().add(card(e));
        }
    }

    private VBox emptyState() {
        FontIcon icon = new FontIcon(Feather.CALENDAR);
        icon.getStyleClass().add("empty-icon");
        Label title = new Label("Nenhum compromisso");
        title.getStyleClass().add("empty-title");
        Label hint = new Label("Clique em \"Novo\" ou escreva abaixo,\npor exemplo: \"marque dentista às 15h\".");
        hint.getStyleClass().add("empty-hint");
        hint.setWrapText(true);
        VBox box = new VBox(8, icon, title, hint);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("empty-state");
        return box;
    }

    private HBox card(Event e) {
        Label time = new Label(timeText(e));
        time.getStyleClass().add("event-time");
        time.setMinWidth(Region.USE_PREF_SIZE);

        Region bar = new Region();
        bar.getStyleClass().add("event-bar");

        Label title = new Label(e.title());
        title.getStyleClass().add("event-title");
        title.setWrapText(true);
        VBox text = new VBox(3, title);
        if (e.location() != null) {
            Label loc = new Label(e.location(), new FontIcon(Feather.MAP_PIN));
            loc.getStyleClass().add("event-meta");
            text.getChildren().add(loc);
        }
        if (e.description() != null) {
            Label desc = new Label(e.description());
            desc.getStyleClass().add("event-meta");
            desc.setWrapText(true);
            text.getChildren().add(desc);
        }
        HBox.setHgrow(text, Priority.ALWAYS);

        HBox card = new HBox(12, time, bar, text);
        card.getStyleClass().add("event-card");
        card.setAlignment(Pos.CENTER_LEFT);
        card.setOnMouseClicked(ev -> {
            if (ev.getButton() == MouseButton.PRIMARY) {
                onOpen.accept(e);
            }
        });
        MenuItem edit = new MenuItem("Editar", new FontIcon(Feather.EDIT_2));
        edit.setOnAction(ev -> onOpen.accept(e));
        MenuItem delete = new MenuItem("Excluir", new FontIcon(Feather.TRASH_2));
        delete.setOnAction(ev -> onDelete.accept(e));
        ContextMenu menu = new ContextMenu(edit, delete);
        card.setOnContextMenuRequested(ev -> menu.show(card, ev.getScreenX(), ev.getScreenY()));
        return card;
    }

    /** Início e término em linhas separadas, ou "Dia todo". */
    private static String timeText(Event e) {
        if (e.allDay()) {
            return "Dia\ntodo";
        }
        String time = TextUtil.time(e.startTime());
        return e.endTime() == null ? time : time + "\n" + TextUtil.time(e.endTime());
    }
}
