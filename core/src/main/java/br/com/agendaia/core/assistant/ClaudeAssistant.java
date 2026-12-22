package br.com.agendaia.core.assistant;

import br.com.agendaia.core.assistant.AssistantCommand.Action;
import br.com.agendaia.core.model.Event;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.models.beta.messages.StructuredMessageCreateParams;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Assistente online que usa o Claude (API da Anthropic) com saída estruturada: o modelo devolve
 * diretamente um JSON no formato de {@link Reply}, sem precisar interpretar texto livre.
 */
public final class ClaudeAssistant implements Assistant {

    public static final String DEFAULT_MODEL = "claude-opus-5-5";

    private static final String SYSTEM_PROMPT = """
            Você é o assistente de uma agenda pessoal em português do Brasil. Transforme o pedido do \
            usuário em exatamente UMA ação sobre a agenda.

            Ações:
            - CREATE: criar um compromisso. O título deve ser curto e natural (ex.: "Reunião com a empresa"), \
            sem data nem horário dentro dele.
            - UPDATE: alterar um compromisso que já existe. Use o id da lista de compromissos e preencha \
            somente os campos que mudam.
            - DELETE: excluir um compromisso que já existe, usando o id da lista.
            - LIST: o usuário quer saber o que tem marcado. Preencha date com o dia consultado e escreva em \
            reply um resumo dos compromissos do período pedido, usando a lista.
            - NONE: o pedido não tem relação com a agenda, ou é ambíguo demais. Explique em reply ou faça \
            uma pergunta curta.

            Datas relativas ("amanhã", "sexta", "semana que vem") partem da data de hoje informada. "Dia N" \
            sem mês é a próxima ocorrência desse dia: neste mês, ou no próximo se o dia já passou. Horários \
            sem período, como "às 3", em geral são da tarde.

            Formato: date em AAAA-MM-DD, horários em HH:MM (24 h). Campos que não se aplicam ficam como \
            string vazia. reply é uma frase curta e simpática confirmando o que foi feito.""";

    /** Formato da resposta do modelo (o esquema JSON é gerado a partir deste record). */
    public record Reply(
            @JsonPropertyDescription("Ação a executar na agenda") Action action,
            @JsonPropertyDescription("id do compromisso existente (UPDATE/DELETE) ou string vazia") String eventId,
            @JsonPropertyDescription("título do compromisso ou string vazia") String title,
            @JsonPropertyDescription("data AAAA-MM-DD ou string vazia") String date,
            @JsonPropertyDescription("horário de início HH:MM ou string vazia (dia inteiro)") String startTime,
            @JsonPropertyDescription("horário de término HH:MM ou string vazia") String endTime,
            @JsonPropertyDescription("local ou string vazia") String location,
            @JsonPropertyDescription("observações ou string vazia") String description,
            @JsonPropertyDescription("resposta curta ao usuário, em português") String reply) {
    }

    private final AnthropicClient client;
    private final String model;

    /**
     * @param apiKey chave da API; se vazia, usa as credenciais do ambiente (ANTHROPIC_API_KEY ou o
     *               login feito com {@code ant auth login})
     */
    public ClaudeAssistant(String apiKey, String model) {
        AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder()
                .fromEnv()
                .timeout(Duration.ofSeconds(20))
                // poucas tentativas: se a rede travar, o assistente offline assume rápido
                .maxRetries(1);
        if (apiKey != null && !apiKey.isBlank()) {
            builder.apiKey(apiKey.strip());
        }
        this.client = builder.build();
        this.model = model == null || model.isBlank() ? DEFAULT_MODEL : model.strip();
    }

    @Override
    public String name() {
        return "Claude";
    }

    @Override
    public AssistantCommand interpret(String message, Context context) throws AssistantException {
        StructuredMessageCreateParams<Reply> params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(16000L)
                .system(SYSTEM_PROMPT)
                // esforço baixo: a tarefa é simples e a resposta precisa ser rápida na interface
                .outputConfig(Reply.class, BetaOutputConfig.Effort.LOW)
                // se o modelo recusar o pedido, o servidor tenta automaticamente outro modelo
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                .fallbacksDefault()
                .addUserMessage(describeContext(context) + "\n\nPedido do usuário: " + message)
                .build();
        try {
            var response = client.beta().messages().create(params);
            if (response.stopReason().filter(r -> r.equals(BetaStopReason.REFUSAL)).isPresent()) {
                throw new AssistantException("O Claude recusou o pedido.", null);
            }
            Reply reply = response.content().stream()
                    .flatMap(block -> block.text().stream())
                    .map(typed -> typed.text())
                    .findFirst()
                    .orElseThrow(() -> new AssistantException("Resposta vazia do Claude.", null));
            return toCommand(reply);
        } catch (AnthropicException | IllegalArgumentException e) {
            throw new AssistantException("Falha ao consultar o Claude: " + e.getMessage(), e);
        }
    }

    private static String describeContext(Context context) {
        StringBuilder sb = new StringBuilder()
                .append("Hoje é ").append(TextUtil.longDate(context.today()))
                .append(" (").append(context.today()).append("), agora são ")
                .append(TextUtil.time(context.now())).append(".\n\nCompromissos (id | data | horário | título | local):\n");
        if (context.events().isEmpty()) {
            sb.append("(nenhum)\n");
        }
        for (Event e : context.events()) {
            sb.append(e.id()).append(" | ").append(e.date()).append(" | ")
                    .append(describeTime(e))
                    .append(" | ").append(e.title()).append(" | ")
                    .append(e.location() == null ? "" : e.location()).append('\n');
        }
        return sb.toString();
    }

    /** "dia todo", "14:00" ou "14:00-15:00". */
    private static String describeTime(Event e) {
        if (e.allDay()) {
            return "dia todo";
        }
        String time = TextUtil.time(e.startTime());
        return e.endTime() == null ? time : time + "-" + TextUtil.time(e.endTime());
    }

    static AssistantCommand toCommand(Reply r) {
        Action action = r.action() == null ? Action.NONE : r.action();
        return new AssistantCommand(action, blankToNull(r.eventId()), blankToNull(r.title()), parseDate(r.date()),
                parseTime(r.startTime()), parseTime(r.endTime()), blankToNull(r.location()),
                blankToNull(r.description()), blankToNull(r.reply()));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private static LocalDate parseDate(String s) {
        String value = blankToNull(s);
        try {
            return value == null ? null : LocalDate.parse(value);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static LocalTime parseTime(String s) {
        String value = blankToNull(s);
        try {
            return value == null ? null : LocalTime.parse(value);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
