package br.com.agendaia.desktop.data;

import br.com.agendaia.core.model.Event;
import br.com.agendaia.core.model.EventStore;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Banco local (SQLite) do computador. A agenda funciona 100% a partir dele, com ou sem internet.
 *
 * <p>Cada evento alterado localmente fica marcado como {@code dirty} até ser enviado ao servidor.
 */
public final class EventRepository implements EventStore, AutoCloseable {

    private static final String SELECT_EVENTS = "SELECT id, title, description, location, date, start_time, "
            + "end_time, reminder_minutes, updated_at, deleted FROM events";

    private final Connection connection;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    public EventRepository(Path dbFile) {
        try {
            connection = DriverManager.getConnection("jdbc:sqlite:" + dbFile.toAbsolutePath());
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS events (
                            id               TEXT PRIMARY KEY,
                            title            TEXT    NOT NULL,
                            description      TEXT,
                            location         TEXT,
                            date             TEXT    NOT NULL,
                            start_time       TEXT,
                            end_time         TEXT,
                            reminder_minutes INTEGER,
                            updated_at       INTEGER NOT NULL,
                            deleted          INTEGER NOT NULL DEFAULT 0,
                            dirty            INTEGER NOT NULL DEFAULT 1)""");
                st.execute("CREATE INDEX IF NOT EXISTS idx_events_date ON events(date)");
                st.execute("CREATE TABLE IF NOT EXISTS meta (key TEXT PRIMARY KEY, value TEXT)");
            }
        } catch (SQLException e) {
            throw new DataException("Não foi possível abrir o banco local " + dbFile, e);
        }
    }

    /** Avisado sempre que os dados mudam (edição local ou sincronização). */
    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    private void fireChanged() {
        listeners.forEach(Runnable::run);
    }

    // ------------------------------------------------------------------ leitura

    @Override
    public synchronized Optional<Event> find(String id) {
        return query(SELECT_EVENTS + " WHERE id = ?", id).stream().findFirst();
    }

    @Override
    public synchronized List<Event> between(LocalDate from, LocalDate to) {
        return query(SELECT_EVENTS + " WHERE deleted = 0 AND date BETWEEN ? AND ? "
                + "ORDER BY date, start_time IS NOT NULL, start_time, title COLLATE NOCASE", from.toString(), to.toString());
    }

    /** Dias que têm pelo menos um compromisso (para as marcações do calendário). */
    public synchronized Set<LocalDate> datesWithEvents(LocalDate from, LocalDate to) {
        Set<LocalDate> dates = new TreeSet<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT DISTINCT date FROM events WHERE deleted = 0 AND date BETWEEN ? AND ?")) {
            ps.setString(1, from.toString());
            ps.setString(2, to.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    dates.add(LocalDate.parse(rs.getString(1)));
                }
            }
        } catch (SQLException e) {
            throw new DataException("Erro ao ler o calendário", e);
        }
        return dates;
    }

    // ------------------------------------------------------------------ escrita local

    @Override
    public void save(Event event) {
        synchronized (this) {
            upsert(event, true);
        }
        fireChanged();
    }

    // ------------------------------------------------------------------ sincronização

    public synchronized List<Event> pendingChanges() {
        return query(SELECT_EVENTS + " WHERE dirty = 1");
    }

    /** Marca como enviados, desde que não tenham sido alterados de novo durante o envio. */
    public synchronized void markSynced(List<Event> sent) {
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE events SET dirty = 0 WHERE id = ? AND updated_at = ?")) {
            for (Event e : sent) {
                ps.setString(1, e.id());
                ps.setLong(2, e.updatedAt());
                ps.addBatch();
            }
            ps.executeBatch();
        } catch (SQLException e) {
            throw new DataException("Erro ao marcar eventos sincronizados", e);
        }
    }

    /** Aplica o que veio do servidor; a versão local mais nova (ainda não enviada) é preservada. */
    public void applyRemote(List<Event> remote) {
        if (remote.isEmpty()) {
            return;
        }
        boolean changed = false;
        synchronized (this) {
            for (Event incoming : remote) {
                Optional<Event> local = find(incoming.id());
                if (local.isPresent() && local.get().updatedAt() >= incoming.updatedAt()) {
                    continue;
                }
                upsert(incoming, false);
                changed = true;
            }
        }
        if (changed) {
            fireChanged();
        }
    }

    public synchronized long syncCursor() {
        String value = meta("sync_cursor");
        return value == null ? 0 : Long.parseLong(value);
    }

    public synchronized void setSyncCursor(long cursor) {
        setMeta("sync_cursor", Long.toString(cursor));
    }

    /** Ao trocar de servidor/conta: recomeça do zero e reenvia tudo o que existe localmente. */
    public synchronized void resetSyncState() {
        try (Statement st = connection.createStatement()) {
            st.executeUpdate("UPDATE events SET dirty = 1");
        } catch (SQLException e) {
            throw new DataException("Erro ao reiniciar a sincronização", e);
        }
        setSyncCursor(0);
    }

    // ------------------------------------------------------------------ internos

    private void upsert(Event e, boolean dirty) {
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO events (id, title, description, location, date, start_time, end_time,
                                    reminder_minutes, updated_at, deleted, dirty)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    title = excluded.title, description = excluded.description, location = excluded.location,
                    date = excluded.date, start_time = excluded.start_time, end_time = excluded.end_time,
                    reminder_minutes = excluded.reminder_minutes, updated_at = excluded.updated_at,
                    deleted = excluded.deleted, dirty = excluded.dirty""")) {
            ps.setString(1, e.id());
            ps.setString(2, e.title());
            ps.setString(3, e.description());
            ps.setString(4, e.location());
            ps.setString(5, e.date().toString());
            ps.setString(6, e.startTime() == null ? null : e.startTime().toString());
            ps.setString(7, e.endTime() == null ? null : e.endTime().toString());
            if (e.reminderMinutes() == null) {
                ps.setNull(8, Types.INTEGER);
            } else {
                ps.setInt(8, e.reminderMinutes());
            }
            ps.setLong(9, e.updatedAt());
            ps.setInt(10, e.deleted() ? 1 : 0);
            ps.setInt(11, dirty ? 1 : 0);
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw new DataException("Erro ao salvar o evento", ex);
        }
    }

    private List<Event> query(String sql, String... params) {
        List<Event> result = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setString(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Integer reminder = rs.getObject("reminder_minutes") == null ? null : rs.getInt("reminder_minutes");
                    result.add(new Event(
                            rs.getString("id"),
                            rs.getString("title"),
                            rs.getString("description"),
                            rs.getString("location"),
                            LocalDate.parse(rs.getString("date")),
                            parseTime(rs.getString("start_time")),
                            parseTime(rs.getString("end_time")),
                            reminder,
                            rs.getLong("updated_at"),
                            rs.getInt("deleted") == 1));
                }
            }
        } catch (SQLException e) {
            throw new DataException("Erro ao consultar eventos", e);
        }
        return result;
    }

    private static LocalTime parseTime(String s) {
        return s == null ? null : LocalTime.parse(s);
    }

    private String meta(String key) {
        try (PreparedStatement ps = connection.prepareStatement("SELECT value FROM meta WHERE key = ?")) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        } catch (SQLException e) {
            throw new DataException("Erro ao ler configuração interna", e);
        }
    }

    private void setMeta(String key, String value) {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value")) {
            ps.setString(1, key);
            ps.setString(2, value);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataException("Erro ao gravar configuração interna", e);
        }
    }

    @Override
    public synchronized void close() {
        try {
            connection.close();
        } catch (SQLException ignored) {
            // encerrando o app
        }
    }

    public static final class DataException extends RuntimeException {
        public DataException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
