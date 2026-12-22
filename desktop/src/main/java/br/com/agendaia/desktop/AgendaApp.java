package br.com.agendaia.desktop;

import atlantafx.base.theme.CupertinoDark;
import atlantafx.base.theme.CupertinoLight;
import br.com.agendaia.core.assistant.ClaudeAssistant;
import br.com.agendaia.core.assistant.FallbackAssistant;
import br.com.agendaia.core.assistant.LocalAssistant;
import br.com.agendaia.core.assistant.TextUtil;
import br.com.agendaia.desktop.config.Settings;
import br.com.agendaia.desktop.data.EventRepository;
import br.com.agendaia.desktop.sync.SyncService;
import br.com.agendaia.desktop.system.AppIcon;
import br.com.agendaia.desktop.system.AutoStart;
import br.com.agendaia.desktop.system.ReminderService;
import br.com.agendaia.desktop.system.SingleInstance;
import br.com.agendaia.desktop.system.TrayManager;
import br.com.agendaia.desktop.ui.MainView;
import br.com.agendaia.desktop.ui.SettingsDialog;
import br.com.agendaia.desktop.ui.Theme;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Aplicação JavaFX: liga banco local, sincronização, assistente, bandeja e lembretes. */
public final class AgendaApp extends Application {

    private static volatile AgendaApp instance;

    private Settings settings;
    private EventRepository repository;
    private SyncService sync;
    private ReminderService reminders;
    private final TrayManager tray = new TrayManager();
    private volatile FallbackAssistant assistant;
    private Stage stage;
    private MainView view;
    private boolean trayAvailable;
    private boolean trayHintShown;
    private String syncSignature;

    /** Chamado quando outra cópia do app é aberta: só mostra a janela desta. */
    static void requestShow() {
        AgendaApp app = instance;
        if (app != null) {
            Platform.runLater(app::showWindow);
        }
    }

    @Override
    public void init() {
        instance = this;
        Locale.setDefault(TextUtil.PT_BR);
        settings = Settings.load();
        repository = new EventRepository(Settings.dataDir().resolve("agenda.db"));
        DevTools.seedDemoIfRequested(repository);
        sync = new SyncService(repository, () -> new SyncService.Target(settings.syncUrl(), settings.syncToken()));
        syncSignature = syncSignature();
        assistant = buildAssistant();
    }

    @Override
    public void start(Stage primaryStage) {
        this.stage = primaryStage;
        Platform.setImplicitExit(false);
        applyTheme();

        view = new MainView(repository, () -> assistant, this::openSettings, this::toggleTheme,
                sync::requestSync);
        Scene scene = new Scene(view, 1040, 680);
        stage.setScene(scene);
        stage.setTitle("Agenda IA");
        stage.getIcons().setAll(AppIcon.fxIcons());
        stage.setMinWidth(860);
        stage.setMinHeight(580);
        updateDarkClass();

        trayAvailable = tray.install(
                () -> Platform.runLater(this::showWindow),
                () -> Platform.runLater(() -> {
                    showWindow();
                    view.newEvent();
                }),
                () -> Platform.runLater(this::quit));
        stage.setOnCloseRequest(e -> {
            if (trayAvailable) {
                e.consume();
                hideToTray();
            } else {
                quit();
            }
        });

        repository.addListener(sync::requestSync);
        sync.setStatusListener(status -> Platform.runLater(() -> view.setSyncStatus(status)));
        sync.start();
        reminders = new ReminderService(repository, tray::notify);
        reminders.start();
        applyAutostart();

        if (!getParameters().getRaw().contains(AutoStart.MINIMIZED_ARG) || !trayAvailable) {
            showWindow();
        }
        scheduleDevSnapshot(scene);
    }

    /** Somente desenvolvimento: envia um pedido de exemplo e salva uma captura da tela (ver {@link DevTools}). */
    private void scheduleDevSnapshot(Scene scene) {
        String target = DevTools.snapshotTarget();
        if (target == null) {
            return;
        }
        String ask = System.getProperty("agenda.demoAsk");
        if (ask != null && !ask.isBlank()) {
            view.submit(ask);
        }
        PauseTransition wait = new PauseTransition(Duration.seconds(3));
        wait.setOnFinished(e -> {
            try {
                DevTools.snapshot(scene, Path.of(target));
            } catch (IOException ex) {
                System.err.println("[dev] falha ao salvar captura: " + ex.getMessage());
            }
            quit();
        });
        wait.play();
    }

    private void showWindow() {
        if (stage == null) {
            return;
        }
        stage.show();
        stage.setIconified(false);
        stage.toFront();
        stage.requestFocus();
        view.focusAssistant();
    }

    private void hideToTray() {
        stage.hide();
        if (!trayHintShown) {
            tray.notify("A agenda continua aberta", "Ela fica aqui na bandeja, perto do relógio. Clique no ícone para abrir.");
            trayHintShown = true;
        }
    }

    private FallbackAssistant buildAssistant() {
        ClaudeAssistant claude = null;
        boolean hasCredentials = !settings.apiKey().isBlank()
                || isEnvSet("ANTHROPIC_API_KEY")
                || isEnvSet("ANTHROPIC_AUTH_TOKEN")
                // login feito com "ant auth login" (credenciais em ~/.config/anthropic)
                || Files.isDirectory(Path.of(System.getProperty("user.home"), ".config", "anthropic"));
        if (settings.aiEnabled() && hasCredentials) {
            try {
                claude = new ClaudeAssistant(settings.apiKey(), settings.model());
            } catch (RuntimeException e) {
                System.err.println("[assistente] IA online indisponível: " + e.getMessage());
            }
        }
        return new FallbackAssistant(claude, new LocalAssistant());
    }

    private static boolean isEnvSet(String name) {
        String value = System.getenv(name);
        return value != null && !value.isBlank();
    }

    private void openSettings() {
        boolean saved = new SettingsDialog(stage, settings).showAndWait().orElse(false);
        if (!saved) {
            return;
        }
        assistant = buildAssistant();
        view.refreshEngine();
        String signature = syncSignature();
        if (!signature.equals(syncSignature)) {
            syncSignature = signature;
            repository.resetSyncState(); // nova conta/servidor: reenvia tudo deste computador
        }
        sync.requestSync();
        applyTheme();
        updateDarkClass();
        applyAutostart();
    }

    private String syncSignature() {
        return settings.syncUrl() + "|" + settings.syncToken();
    }

    private void applyAutostart() {
        if (AutoStart.supported()) {
            boolean enabled = settings.autostart();
            Thread.ofPlatform().name("agenda-autostart").daemon().start(() -> AutoStart.apply(enabled));
        }
    }

    private void toggleTheme() {
        settings.setTheme(isDark() ? Settings.Theme.LIGHT : Settings.Theme.DARK);
        settings.save();
        applyTheme();
        updateDarkClass();
    }

    private void applyTheme() {
        Application.setUserAgentStylesheet(isDark()
                ? new CupertinoDark().getUserAgentStylesheet()
                : new CupertinoLight().getUserAgentStylesheet());
    }

    private void updateDarkClass() {
        Theme.setDark(isDark());
        if (view != null) {
            Theme.style(view);
        }
    }

    private boolean isDark() {
        return settings.theme() == Settings.Theme.DARK;
    }

    private void quit() {
        if (view != null) {
            view.shutdown();
        }
        if (reminders != null) {
            reminders.close();
        }
        sync.close();
        tray.remove();
        repository.close();
        SingleInstance.release();
        Platform.exit();
        System.exit(0);
    }
}
