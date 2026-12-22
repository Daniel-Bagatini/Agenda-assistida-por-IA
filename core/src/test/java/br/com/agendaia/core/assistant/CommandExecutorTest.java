package br.com.agendaia.core.assistant;

import br.com.agendaia.core.assistant.AssistantCommand.Action;
import br.com.agendaia.core.model.Event;
import br.com.agendaia.core.model.EventStore;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandExecutorTest {

    static final class MemoryStore implements EventStore {
        final Map<String, Event> events = new HashMap<>();

        @Override
        public Optional<Event> find(String id) {
            return Optional.ofNullable(events.get(id));
        }

        @Override
        public void save(Event event) {
            events.put(event.id(), event);
        }

        @Override
        public List<Event> between(LocalDate from, LocalDate to) {
            return events.values().stream()
                    .filter(e -> !e.deleted() && !e.date().isBefore(from) && !e.date().isAfter(to))
                    .sorted(Event.CHRONOLOGICAL).toList();
        }
    }

    private final MemoryStore store = new MemoryStore();
    private final CommandExecutor executor = new CommandExecutor(store);
    private static final LocalDate DAY = LocalDate.of(2026, 12, 25);

    @Test
    void criaAlteraEExclui() {
        var created = executor.execute(new AssistantCommand(Action.CREATE, null, "Reunião", DAY,
                LocalTime.of(14, 0), null, null, null, null));
        assertTrue(created.changed());
        assertEquals(DAY, created.focusDate());
        Event event = store.between(DAY, DAY).getFirst();

        executor.execute(new AssistantCommand(Action.UPDATE, event.id(), null, DAY.plusDays(1), null, null,
                null, null, null));
        Event moved = store.find(event.id()).orElseThrow();
        assertEquals(DAY.plusDays(1), moved.date());
        assertEquals(LocalTime.of(14, 0), moved.startTime(), "mudar só a data mantém o horário");

        executor.execute(new AssistantCommand(Action.DELETE, event.id(), null, null, null, null, null, null, null));
        assertTrue(store.find(event.id()).orElseThrow().deleted());
        assertTrue(store.between(DAY, DAY.plusDays(1)).isEmpty());
    }

    @Test
    void listaODia() {
        store.save(Event.create("Dentista", DAY, LocalTime.of(9, 0), null, null, null));
        var result = executor.execute(new AssistantCommand(Action.LIST, null, null, DAY, null, null, null, null, null));
        assertTrue(result.reply().contains("09:00 Dentista"), result.reply());
    }
}
