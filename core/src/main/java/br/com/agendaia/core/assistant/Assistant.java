package br.com.agendaia.core.assistant;

import br.com.agendaia.core.model.Event;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Interpreta um pedido em linguagem natural ("marque reunião dia 25 com a empresa"). */
public interface Assistant {

    /** Nome curto exibido na interface (ex.: "Claude" ou "Offline"). */
    String name();

    AssistantCommand interpret(String message, Context context) throws AssistantException;

    /**
     * O que o assistente sabe no momento do pedido.
     *
     * @param events eventos próximos (e alguns recentes), para que ele saiba o que pode alterar ou excluir
     */
    record Context(LocalDate today, LocalTime now, List<Event> events) {
        public Context {
            events = List.copyOf(events);
        }
    }

    class AssistantException extends Exception {
        public AssistantException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
