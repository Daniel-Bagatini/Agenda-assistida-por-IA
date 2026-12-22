package br.com.agendaia.desktop.system;

import br.com.agendaia.core.assistant.TextUtil;
import br.com.agendaia.core.model.Event;
import br.com.agendaia.desktop.data.EventRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

/** Mostra uma notificação do Windows alguns minutos antes de cada compromisso com horário. */
public final class ReminderService implements AutoCloseable {

    private final EventRepository repository;
    private final BiConsumer<String, String> notifier;
    private final Set<String> alreadyNotified = ConcurrentHashMap.newKeySet();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("agenda-lembretes").daemon().factory());

    public ReminderService(EventRepository repository, BiConsumer<String, String> notifier) {
        this.repository = repository;
        this.notifier = notifier;
    }

    public void start() {
        scheduler.scheduleWithFixedDelay(this::check, 5, 30, TimeUnit.SECONDS);
    }

    void check() {
        try {
            LocalDateTime now = LocalDateTime.now();
            LocalDate today = now.toLocalDate();
            for (Event e : repository.between(today, today.plusDays(1))) {
                if (e.allDay() || e.reminderMinutes() == null) {
                    continue;
                }
                LocalDateTime start = e.date().atTime(e.startTime());
                LocalDateTime remindAt = start.minusMinutes(e.reminderMinutes());
                String key = e.id() + "@" + e.updatedAt();
                if (!now.isBefore(remindAt) && now.isBefore(start.plusMinutes(1)) && alreadyNotified.add(key)) {
                    String when = e.reminderMinutes() == 0 ? "Agora" : "Às " + TextUtil.time(e.startTime());
                    notifier.accept(e.title(), when + (e.location() == null ? "" : " · " + e.location()));
                }
            }
        } catch (RuntimeException ex) {
            System.err.println("[lembretes] " + ex.getMessage());
        }
    }

    @Override
    public void close() {
        scheduler.shutdownNow();
    }
}
