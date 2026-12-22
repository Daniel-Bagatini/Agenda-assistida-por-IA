package br.com.agendaia.server;

import br.com.agendaia.core.json.Json;
import br.com.agendaia.core.model.Event;
import br.com.agendaia.core.sync.SyncProtocol;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Banco do servidor (SQLite). Cada alteração aceita recebe um número de revisão crescente; os
 * aparelhos pedem "tudo depois da revisão X", o que torna a sincronização incremental.
 */
final class ServerStore implements AutoCloseable {

    private final Connection connection;
    private long revision;

    ServerStore(Path dbFile) throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite:" + dbFile.toAbsolutePath());
        try (Statement st = connection.createStatement()) {
            st.execute("PRAGMA journal_mode=WAL");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS events (
                        user_key   TEXT    NOT NULL,
                        id         TEXT    NOT NULL,
                        data       TEXT    NOT NULL,
                        updated_at INTEGER NOT NULL,
                        revision   INTEGER NOT NULL,
                        PRIMARY KEY (user_key, id))""");
            st.execute("CREATE INDEX IF NOT EXISTS idx_events_rev ON events(user_key, revision)");
            try (ResultSet rs = st.executeQuery("SELECT COALESCE(MAX(revision), 0) FROM events")) {
                revision = rs.getLong(1);
            }
        }
    }

    /** Aplica as alterações do aparelho ("a última escrita vence") e devolve o que ele ainda não tem. */
    synchronized SyncProtocol.Response sync(String userKey, SyncProtocol.Request request) throws SQLException {
        connection.setAutoCommit(false);
        try {
            for (Event change : request.changes()) {
                apply(userKey, change);
            }
            connection.commit();
        } catch (SQLException | RuntimeException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }

        List<Event> changes = new ArrayList<>();
        long cursor = request.since();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT data, revision FROM events WHERE user_key = ? AND revision > ? ORDER BY revision")) {
            ps.setString(1, userKey);
            ps.setLong(2, request.since());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    changes.add(Json.read(rs.getString(1).getBytes(StandardCharsets.UTF_8), Event.class));
                    cursor = Math.max(cursor, rs.getLong(2));
                }
            }
        }
        return new SyncProtocol.Response(cursor, changes);
    }

    private void apply(String userKey, Event change) throws SQLException {
        try (PreparedStatement find = connection.prepareStatement(
                "SELECT updated_at FROM events WHERE user_key = ? AND id = ?")) {
            find.setString(1, userKey);
            find.setString(2, change.id());
            try (ResultSet rs = find.executeQuery()) {
                if (rs.next() && rs.getLong(1) > change.updatedAt()) {
                    return; // o servidor já tem uma versão mais nova
                }
            }
        }
        try (PreparedStatement upsert = connection.prepareStatement("""
                INSERT INTO events (user_key, id, data, updated_at, revision) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(user_key, id) DO UPDATE SET
                    data = excluded.data, updated_at = excluded.updated_at, revision = excluded.revision""")) {
            upsert.setString(1, userKey);
            upsert.setString(2, change.id());
            upsert.setString(3, new String(Json.write(change), StandardCharsets.UTF_8));
            upsert.setLong(4, change.updatedAt());
            upsert.setLong(5, ++revision);
            upsert.executeUpdate();
        }
    }

    @Override
    public synchronized void close() throws SQLException {
        connection.close();
    }
}
