package br.com.agendaia.core.assistant;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * O que o assistente entendeu da mensagem do usuário. Campos não informados ficam {@code null}.
 *
 * @param eventId evento existente afetado (UPDATE/DELETE)
 * @param reply resposta curta para mostrar ao usuário (pode ser {@code null}; o executor gera uma)
 */
public record AssistantCommand(
        Action action,
        String eventId,
        String title,
        LocalDate date,
        LocalTime startTime,
        LocalTime endTime,
        String location,
        String description,
        String reply) {

    public enum Action { CREATE, UPDATE, DELETE, LIST, NONE }

    public static AssistantCommand none(String reply) {
        return new AssistantCommand(Action.NONE, null, null, null, null, null, null, null, reply);
    }
}
