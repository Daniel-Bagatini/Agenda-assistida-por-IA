package br.com.agendaia.desktop.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Preferências do usuário, gravadas em {@code %APPDATA%\AgendaIA\settings.properties}.
 *
 * <p>A pasta pode ser trocada com {@code -Dagenda.home=...} (útil em testes e desenvolvimento).
 */
public final class Settings {

    public enum Theme { LIGHT, DARK }

    private final Path file;
    private final Properties props = new Properties();

    private Settings(Path file) {
        this.file = file;
    }

    public static Path dataDir() {
        String override = System.getProperty("agenda.home");
        Path dir;
        if (override != null && !override.isBlank()) {
            dir = Path.of(override);
        } else {
            String appData = System.getenv("APPDATA");
            dir = appData != null ? Path.of(appData, "AgendaIA") : Path.of(System.getProperty("user.home"), ".agenda-ia");
        }
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return dir;
    }

    public static Settings load() {
        Settings s = new Settings(dataDir().resolve("settings.properties"));
        if (Files.exists(s.file)) {
            try (InputStream in = Files.newInputStream(s.file)) {
                s.props.load(in);
            } catch (IOException e) {
                System.err.println("[config] não foi possível ler " + s.file + ": " + e.getMessage());
            }
        }
        return s;
    }

    public synchronized void save() {
        try (OutputStream out = Files.newOutputStream(file)) {
            props.store(out, "Agenda IA - preferências");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String get(String key) {
        return props.getProperty(key, "").strip();
    }

    private void set(String key, String value) {
        props.setProperty(key, value == null ? "" : value.strip());
    }

    /** Chave da API da Anthropic; vazia = usar ANTHROPIC_API_KEY / login do ambiente, se houver. */
    public synchronized String apiKey() {
        return get("ai.apiKey");
    }

    public synchronized void setApiKey(String v) {
        set("ai.apiKey", v);
    }

    public synchronized String model() {
        return get("ai.model");
    }

    public synchronized void setModel(String v) {
        set("ai.model", v);
    }

    /** IA online ligada? Quando desligada, só o assistente offline é usado. */
    public synchronized boolean aiEnabled() {
        return !"false".equals(get("ai.enabled"));
    }

    public synchronized void setAiEnabled(boolean v) {
        set("ai.enabled", Boolean.toString(v));
    }

    public synchronized String syncUrl() {
        return get("sync.url");
    }

    public synchronized void setSyncUrl(String v) {
        set("sync.url", v);
    }

    public synchronized String syncToken() {
        return get("sync.token");
    }

    public synchronized void setSyncToken(String v) {
        set("sync.token", v);
    }

    public synchronized boolean autostart() {
        return !"false".equals(get("app.autostart"));
    }

    public synchronized void setAutostart(boolean v) {
        set("app.autostart", Boolean.toString(v));
    }

    public synchronized Theme theme() {
        return "dark".equalsIgnoreCase(get("app.theme")) ? Theme.DARK : Theme.LIGHT;
    }

    public synchronized void setTheme(Theme theme) {
        set("app.theme", theme.name().toLowerCase());
    }
}
