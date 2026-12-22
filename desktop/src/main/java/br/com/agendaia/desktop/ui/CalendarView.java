package br.com.agendaia.desktop.ui;

import br.com.agendaia.core.assistant.TextUtil;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.HPos;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.RowConstraints;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.Set;
import java.util.function.BiFunction;

/** Calendário mensal com navegação, destaque do dia de hoje e marcação dos dias com compromissos. */
public final class CalendarView extends VBox {

    private static final DateTimeFormatter MONTH_TITLE = DateTimeFormatter.ofPattern("MMMM 'de' yyyy", TextUtil.PT_BR);
    private static final String[] WEEKDAY_LETTERS = {"D", "S", "T", "Q", "Q", "S", "S"};

    private final ObjectProperty<LocalDate> selectedDate = new SimpleObjectProperty<>(LocalDate.now());
    private final ObjectProperty<YearMonth> month = new SimpleObjectProperty<>(YearMonth.now());
    private final BiFunction<LocalDate, LocalDate, Set<LocalDate>> eventDays;
    private final Label monthLabel = new Label();
    private final GridPane grid = new GridPane();

    /** @param eventDays consulta os dias com eventos num intervalo (inclusive) */
    public CalendarView(BiFunction<LocalDate, LocalDate, Set<LocalDate>> eventDays) {
        this.eventDays = eventDays;
        getStyleClass().addAll("card", "calendar");
        setSpacing(14);

        Button prev = iconButton(Feather.CHEVRON_LEFT, "Mês anterior");
        prev.setOnAction(e -> month.set(month.get().minusMonths(1)));
        Button next = iconButton(Feather.CHEVRON_RIGHT, "Próximo mês");
        next.setOnAction(e -> month.set(month.get().plusMonths(1)));
        Button today = new Button("Hoje");
        today.getStyleClass().addAll("today-button", "small");
        today.setOnAction(e -> select(LocalDate.now()));

        monthLabel.getStyleClass().add("month-label");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(6, monthLabel, spacer, today, prev, next);
        header.setAlignment(Pos.CENTER_LEFT);

        for (int c = 0; c < 7; c++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(100.0 / 7);
            cc.setHalignment(HPos.CENTER);
            grid.getColumnConstraints().add(cc);
        }
        for (int r = 0; r < 7; r++) {
            RowConstraints rc = new RowConstraints();
            rc.setValignment(VPos.CENTER);
            rc.setVgrow(r == 0 ? Priority.NEVER : Priority.ALWAYS);
            grid.getRowConstraints().add(rc);
        }
        grid.setHgap(4);
        grid.setVgap(4);
        grid.getStyleClass().add("calendar-grid");
        VBox.setVgrow(grid, Priority.ALWAYS);

        getChildren().addAll(header, grid);
        month.addListener((obs, o, n) -> refresh());
        selectedDate.addListener((obs, o, n) -> {
            if (n != null && !YearMonth.from(n).equals(month.get())) {
                month.set(YearMonth.from(n));
            } else {
                refresh();
            }
        });
        refresh();
    }

    public ObjectProperty<LocalDate> selectedDateProperty() {
        return selectedDate;
    }

    public void select(LocalDate date) {
        selectedDate.set(date);
    }

    /** Redesenha o mês (chamar quando os eventos mudarem). */
    public void refresh() {
        YearMonth ym = month.get();
        monthLabel.setText(TextUtil.capitalize(MONTH_TITLE.format(ym)));
        grid.getChildren().clear();
        for (int c = 0; c < 7; c++) {
            Label letter = new Label(WEEKDAY_LETTERS[c]);
            letter.getStyleClass().add("weekday");
            grid.add(letter, c, 0);
        }
        LocalDate first = ym.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));
        LocalDate last = first.plusDays(41);
        Set<LocalDate> busy = eventDays.apply(first, last);
        LocalDate today = LocalDate.now();
        for (int i = 0; i < 42; i++) {
            LocalDate day = first.plusDays(i);
            grid.add(dayCell(day, ym, today, busy.contains(day)), i % 7, 1 + i / 7);
        }
    }

    private StackPane dayCell(LocalDate day, YearMonth ym, LocalDate today, boolean hasEvents) {
        Label number = new Label(Integer.toString(day.getDayOfMonth()));
        number.getStyleClass().add("day-number");
        Circle dot = new Circle(2.6);
        dot.getStyleClass().add("event-dot");
        dot.setVisible(hasEvents);
        VBox content = new VBox(2, number, dot);
        content.setAlignment(Pos.CENTER);

        StackPane cell = new StackPane(content);
        cell.getStyleClass().add("day-cell");
        cell.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        if (!YearMonth.from(day).equals(ym)) {
            cell.getStyleClass().add("other-month");
        }
        if (day.equals(today)) {
            cell.getStyleClass().add("today");
        }
        if (day.equals(selectedDate.get())) {
            cell.getStyleClass().add("selected");
        }
        cell.setOnMouseClicked(e -> select(day));
        return cell;
    }

    static Button iconButton(Feather icon, String tooltip) {
        Button b = new Button(null, new FontIcon(icon));
        b.getStyleClass().addAll("icon-button", "flat");
        b.setTooltip(new Tooltip(tooltip));
        b.setAccessibleText(tooltip);
        return b;
    }
}
