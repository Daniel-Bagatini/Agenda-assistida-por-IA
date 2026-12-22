package br.com.agendaia.core.assistant;

/**
 * Tenta o assistente principal (Claude) e, se ele não estiver configurado ou falhar (sem internet,
 * chave inválida, recusa...), usa o assistente offline. Assim a agenda nunca fica sem resposta.
 */
public final class FallbackAssistant implements Assistant {

    private final Assistant primary;
    private final Assistant offline;
    private volatile String lastUsed;

    /** @param primary pode ser {@code null} quando a IA online não está configurada */
    public FallbackAssistant(Assistant primary, Assistant offline) {
        this.primary = primary;
        this.offline = offline;
        this.lastUsed = offline.name();
    }

    @Override
    public String name() {
        return primary == null ? offline.name() : primary.name();
    }

    /** Qual assistente respondeu o último pedido. */
    public String lastUsed() {
        return lastUsed;
    }

    @Override
    public AssistantCommand interpret(String message, Context context) throws AssistantException {
        if (primary != null) {
            try {
                AssistantCommand cmd = primary.interpret(message, context);
                lastUsed = primary.name();
                return cmd;
            } catch (AssistantException e) {
                System.err.println("[assistente] " + e.getMessage() + " -> usando modo offline");
            }
        }
        lastUsed = offline.name();
        return offline.interpret(message, context);
    }
}
