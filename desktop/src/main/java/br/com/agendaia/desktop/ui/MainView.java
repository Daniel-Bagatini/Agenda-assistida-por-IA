package br.com.agendaia.desktop.ui;

import br.com.agendaia.core.assistant.Assistant;
import br.com.agendaia.core.assistant.CommandExecutor;
import br.com.agendaia.core.assistant.FallbackAssistant;
import br.com.agendaia.core.model.Event;
import br.com.agendaia.desktop.data.EventRepository;
import br.com.agendaia.desktop.sync.SyncService;
import br.com.agendaia.desktop.system.AppIcon;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/** Tela principal: cabeçalho, calendário + compromissos do dia e o assistente embaixo. */
public final class MainView extends BorderPane {

    private final EventRepository repository;
    private final Supplier<FallbackAssistant> assistant;
    private final CommandExecutor executor;
    private final CalendarView calendar;
    private final DayView dayView;
    private final AssistantBar assistantBar;
    private final Label syncChip = new Label();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("agenda-assistente").daemon().factory());

    public MainView(EventRepository repository, Supplier<FallbackAssistant> assistant,
                    Runnable openSettings, Runnable toggleTheme, Runnable syncNow) {
        this.repository = repository;
        this.assistant = assistant;
        this.executor = new CommandExecutor(repository);
        getStyleClass().add("main");

        // cabeçalho
        ImageView logo = new ImageView(AppIcon.fx(64));
        logo.setFitWidth(30);
        logo.setFitHeight(30);
        Label title = new Label("Agenda");
        title.getStyleClass().add("app-title");
        Label subtitle = new Label("assistida por IA");
        subtitle.getStyleClass().add("app-subtitle");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        syncChip.getStyleClass().add("sync-chip");
        syncChip.setOnMouseClicked(e -> syncNow.run());
        Button theme = CalendarView.iconButton(Feather.MOON, "Alternar tema claro/escuro");
        theme.setOnAction(e -> toggleTheme.run());
        Button settings = CalendarView.iconButton(Feather.SETTINGS, "Configurações");
        settings.setOnAction(e -> openSettings.run());
        HBox header = new HBox(10, logo, title, subtitle, spacer, syncChip, theme, settings);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("header");
        setTop(header);

        // conteúdo
        calendar = new CalendarView(repository::datesWithEvents);
        calendar.setPrefWidth(400);
        calendar.setMinWidth(340);
        dayView = new DayView(this::newEvent, this::editEvent, this::confirmDelete);
        dayView.setMinWidth(300);
        HBox.setHgrow(dayView, Priority.ALWAYS);
        HBox center = new HBox(18, calendar, dayView);
        center.setPadding(new Insets(18, 0, 18, 0));
        setCenter(center);

        assistantBar = new AssistantBar(this::submit);
        setBottom(assistantBar);

        calendar.selectedDateProperty().addListener((obs, o, n) -> refreshDay());
        repository.addListener(() -> Platform.runLater(this::refresh));
        refreshEngine();
        refresh();
    }

    public void refresh() {
        calendar.refresh();
        refreshDay();
    }

    private void refreshDay() {
        LocalDate day = calendar.selectedDateProperty().get();
        dayView.show(day, repository.between(day, day));
    }

    public void refreshEngine() {
        showEngine(assistant.get().name());
    }

    private void showEngine(String name) {
        assistantBar.setEngine(name, !"Offline".equals(name));
    }

    public void focusAssistant() {
        assistantBar.focusInput();
    }

    public void setSyncStatus(SyncService.Status status) {
        Feather icon = switch (status.state()) {
            case SYNCED -> Feather.CLOUD;
            case SYNCING -> Feather.REFRESH_CW;
            case OFFLINE, ERROR -> Feather.CLOUD_OFF;
            case DISABLED -> Feather.HARD_DRIVE;
        };
        syncChip.setGraphic(new FontIcon(icon));
        syncChip.setText(switch (status.state()) {
            case SYNCED -> "Sincronizado";
            case SYNCING -> "Sincronizando…";
            case OFFLINE -> "Offline";
            case ERROR -> "Erro ao sincronizar";
            case DISABLED -> "Somente local";
        });
        syncChip.getStyleClass().removeAll("ok", "warn");
        switch (status.state()) {
            case SYNCED -> syncChip.getStyleClass().add("ok");
            case OFFLINE, ERROR -> syncChip.getStyleClass().add("warn");
            default -> { }
        }
        syncChip.setTooltip(new Tooltip(status.message() + "\nClique para sincronizar agora."));
    }

    // ------------------------------------------------------------------ ações

    public void newEvent() {
        new EventDialog(getScene().getWindow(), null, calendar.selectedDateProperty().get())
                .showAndWait().ifPresent(this::apply);
    }

    private void editEvent(Event event) {
        new EventDialog(getScene().getWindow(), event, event.date()).showAndWait().ifPresent(this::apply);
    }

    private void apply(EventDialog.Result result) {
        switch (result) {
            case EventDialog.Save save -> {
                repository.save(save.event());
                calendar.select(save.event().date());
            }
            case EventDialog.Delete delete -> confirmDelete(delete.event());
        }
    }

    private void confirmDelete(Event event) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, "Excluir \"" + event.title() + "\"?",
                ButtonType.OK, ButtonType.CANCEL);
        alert.initOwner(getScene().getWindow());
        alert.setHeaderText(null);
        alert.setTitle("Excluir compromisso");
        Theme.style(alert.getDialogPane());
        alert.showAndWait().filter(ButtonType.OK::equals)
                .ifPresent(b -> repository.save(event.markDeleted()));
    }

    /** Envia um pedido ao assistente (o mesmo caminho de quando o usuário digita). */
    public void submit(String text) {
        assistantBar.setBusy(true);
        worker.submit(() -> {
            FallbackAssistant a = assistant.get();
            Answer answer = interpret(a, text);
            Platform.runLater(() -> showAnswer(a.lastUsed(), answer));
        });
    }

    /** Resultado de um pedido, pronto para mostrar na interface. */
    private record Answer(String reply, LocalDate focusDate, boolean error) {
    }

    /** Roda fora da thread do JavaFX: consulta o assistente e aplica o comando na agenda. */
    private Answer interpret(FallbackAssistant a, String text) {
        try {
            LocalDate today = LocalDate.now();
            Assistant.Context context = new Assistant.Context(today, LocalTime.now().withNano(0),
                    repository.between(today.minusDays(7), today.plusDays(120)));
            CommandExecutor.Result result = executor.execute(a.interpret(text, context));
            return new Answer(result.reply(), result.focusDate(), false);
        } catch (Exception e) {
            return new Answer("Não consegui concluir o pedido: " + e.getMessage(), null, true);
        }
    }

    private void showAnswer(String engineName, Answer answer) {
        showEngine(engineName);
        assistantBar.showReply(answer.reply(), answer.error());
        if (!answer.error()) {
            assistantBar.clearInput();
        }
        if (answer.focusDate() != null) {
            calendar.select(answer.focusDate());
        }
        assistantBar.setBusy(false);
    }

    public void shutdown() {
        worker.shutdownNow();
    }
}
