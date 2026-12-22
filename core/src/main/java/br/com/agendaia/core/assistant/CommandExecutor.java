package br.com.agendaia.core.assistant;

import br.com.agendaia.core.model.Event;
import br.com.agendaia.core.model.EventStore;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/** Aplica na agenda o comando entendido pelo assistente e monta a resposta ao usuário. */
public final class CommandExecutor {

    private final EventStore store;

    public CommandExecutor(EventStore store) {
        this.store = store;
    }

    /**
     * @param focusDate dia que a interface deve mostrar depois do comando ({@code null} para não mudar)
     */
    public record Result(String reply, LocalDate focusDate, boolean changed) {
    }

    public Result execute(AssistantCommand cmd) {
        return switch (cmd.action()) {
            case CREATE -> create(cmd);
            case UPDATE -> update(cmd);
            case DELETE -> delete(cmd);
            case LIST -> list(cmd);
            case NONE -> new Result(orDefault(cmd.reply(), "Certo."), null, false);
        };
    }

    private Result create(AssistantCommand cmd) {
        LocalDate date = cmd.date() != null ? cmd.date() : LocalDate.now();
        Event event = Event.create(cmd.title(), date, cmd.startTime(), cmd.endTime(), cmd.location(),
                cmd.description());
        store.save(event);
        return new Result(orDefault(cmd.reply(), "Pronto! Marquei \"" + event.title() + "\" para "
                + describeWhen(event) + "."), date, true);
    }

    private Result update(AssistantCommand cmd) {
        Optional<Event> found = findActive(cmd);
        if (found.isEmpty()) {
            return new Result("Não encontrei o compromisso que devo alterar.", null, false);
        }
        Event old = found.get();
        LocalTime start = old.startTime();
        LocalTime end = old.endTime();
        if (cmd.startTime() != null) {
            // novo horário: o término antigo deixa de valer se não vier um novo
            start = cmd.startTime();
            end = cmd.endTime();
        } else if (cmd.date() == null && cmd.endTime() != null) {
            end = cmd.endTime();
        }
        Event updated = old.withDetails(
                orDefault(cmd.title(), old.title()),
                cmd.date() != null ? cmd.date() : old.date(),
                start,
                end,
                orDefault(cmd.location(), old.location()),
                orDefault(cmd.description(), old.description()),
                old.reminderMinutes());
        store.save(updated);
        return new Result(orDefault(cmd.reply(), "Feito! \"" + updated.title() + "\" agora é "
                + describeWhen(updated) + "."), updated.date(), true);
    }

    private Result delete(AssistantCommand cmd) {
        Optional<Event> found = findActive(cmd);
        if (found.isEmpty()) {
            return new Result("Não encontrei o compromisso que devo excluir.", null, false);
        }
        Event old = found.get();
        store.save(old.markDeleted());
        return new Result(orDefault(cmd.reply(), "Removi \"" + old.title() + "\" de " + describeWhen(old) + "."),
                old.date(), true);
    }

    private Result list(AssistantCommand cmd) {
        LocalDate date = cmd.date() != null ? cmd.date() : LocalDate.now();
        if (cmd.reply() != null && !cmd.reply().isBlank()) {
            return new Result(cmd.reply(), date, false);
        }
        List<Event> events = store.between(date, date);
        String when = TextUtil.longDate(date);
        if (events.isEmpty()) {
            return new Result("Nada marcado para " + when + ".", date, false);
        }
        String items = events.stream()
                .map(e -> (e.allDay() ? "dia todo" : TextUtil.time(e.startTime())) + " " + e.title())
                .collect(Collectors.joining("; "));
        return new Result(TextUtil.capitalize(when) + ": " + items + ".", date, false);
    }

    /** O evento indicado pelo comando, se existir e não tiver sido excluído. */
    private Optional<Event> findActive(AssistantCommand cmd) {
        return Optional.ofNullable(cmd.eventId())
                .flatMap(store::find)
                .filter(e -> !e.deleted());
    }

    public static String describeWhen(Event e) {
        String when = TextUtil.longDate(e.date());
        if (!e.allDay()) {
            when += " às " + TextUtil.time(e.startTime());
            if (e.endTime() != null) {
                when += " até " + TextUtil.time(e.endTime());
            }
        }
        return when;
    }

    private static String orDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
