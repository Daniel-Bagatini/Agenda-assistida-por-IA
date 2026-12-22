package br.com.agendaia.core.model;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.Objects;
import java.util.UUID;

/**
 * Um compromisso da agenda.
 *
 * <p>É imutável: cada alteração gera uma nova instância com {@code updatedAt} renovado. Exclusões
 * são "lápides" ({@code deleted = true}) para que a remoção também seja sincronizada entre aparelhos.
 *
 * @param startTime {@code null} quando o evento dura o dia inteiro
 * @param endTime opcional
 * @param reminderMinutes minutos de antecedência do lembrete; {@code null} desativa
 * @param updatedAt instante da última alteração (epoch em milissegundos), usado para resolver conflitos
 */
public record Event(
        String id,
        String title,
        String description,
        String location,
        LocalDate date,
        LocalTime startTime,
        LocalTime endTime,
        Integer reminderMinutes,
        long updatedAt,
        boolean deleted) {

    public static final int DEFAULT_REMINDER_MINUTES = 15;

    /** Ordem de exibição: data, depois eventos de dia inteiro, depois horário. */
    public static final Comparator<Event> CHRONOLOGICAL = Comparator
            .comparing(Event::date)
            .thenComparing(Event::startTime, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(Event::title, String.CASE_INSENSITIVE_ORDER);

    public Event {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(date, "date");
        title = title == null || title.isBlank() ? "Sem título" : title.strip();
        description = blankToNull(description);
        location = blankToNull(location);
    }

    public static Event create(String title, LocalDate date, LocalTime start, LocalTime end,
                               String location, String description) {
        return new Event(UUID.randomUUID().toString(), title, description, location, date, start, end,
                start == null ? null : DEFAULT_REMINDER_MINUTES, System.currentTimeMillis(), false);
    }

    @JsonIgnore
    public boolean allDay() {
        return startTime == null;
    }

    public Event withDetails(String newTitle, LocalDate newDate, LocalTime newStart, LocalTime newEnd,
                             String newLocation, String newDescription, Integer newReminder) {
        return new Event(id, newTitle, newDescription, newLocation, newDate, newStart, newEnd, newReminder,
                System.currentTimeMillis(), deleted);
    }

    public Event markDeleted() {
        return new Event(id, title, description, location, date, startTime, endTime, reminderMinutes,
                System.currentTimeMillis(), true);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
