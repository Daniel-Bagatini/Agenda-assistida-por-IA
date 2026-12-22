package br.com.agendaia.core.assistant;

import br.com.agendaia.core.assistant.AssistantCommand.Action;
import br.com.agendaia.core.model.Event;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LocalAssistantTest {

    /** Terça-feira. */
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);
    private final LocalAssistant assistant = new LocalAssistant();

    private AssistantCommand run(String text, Event... events) {
        return assistant.interpret(text, new Assistant.Context(TODAY, LocalTime.of(9, 0), List.of(events)));
    }

    @Test
    void exemploDoEnunciado() {
        AssistantCommand c = run("marque reuniao dia 25 com a empresa");
        assertEquals(Action.CREATE, c.action());
        assertEquals("Reuniao com a empresa", c.title());
        assertEquals(LocalDate.of(2026, 12, 25), c.date());
        assertNull(c.startTime());
    }

    @Test
    void mantemAcentosEHorario() {
        AssistantCommand c = run("Marque reunião dia 25 às 14h com a empresa");
        assertEquals("Reunião com a empresa", c.title());
        assertEquals(LocalTime.of(14, 0), c.startTime());
    }

    @Test
    void semVerboComDataViraCriacao() {
        AssistantCommand c = run("dentista amanhã às 9h30");
        assertEquals(Action.CREATE, c.action());
        assertEquals("Dentista", c.title());
        assertEquals(LocalDate.of(2026, 12, 23), c.date());
        assertEquals(LocalTime.of(9, 30), c.startTime());
    }

    @Test
    void intervaloEDataNumericaNoAnoSeguinte() {
        AssistantCommand c = run("agende consulta 10/01 das 14h às 15h30");
        assertEquals("Consulta", c.title());
        assertEquals(LocalDate.of(2027, 1, 10), c.date());
        assertEquals(LocalTime.of(14, 0), c.startTime());
        assertEquals(LocalTime.of(15, 30), c.endTime());
    }

    @Test
    void diaDaSemanaEPeriodo() {
        AssistantCommand c = run("lembre-me de ligar para o João sexta às 3 da tarde");
        assertEquals("Ligar para o João", c.title());
        assertEquals(LocalDate.of(2026, 12, 25), c.date());
        assertEquals(LocalTime.of(15, 0), c.startTime());
    }

    @Test
    void diaQueJaPassouVaiParaOProximoMes() {
        assertEquals(LocalDate.of(2027, 1, 5), run("marque academia dia 5").date());
    }

    @Test
    void meioDia() {
        AssistantCommand c = run("marque almoço com a Ana amanhã ao meio-dia");
        assertEquals("Almoço com a Ana", c.title());
        assertEquals(LocalTime.NOON, c.startTime());
    }

    @Test
    void consulta() {
        AssistantCommand c = run("o que tenho amanhã?");
        assertEquals(Action.LIST, c.action());
        assertEquals(LocalDate.of(2026, 12, 23), c.date());
    }

    @Test
    void excluiPeloTitulo() {
        Event reuniao = Event.create("Reunião com a empresa", LocalDate.of(2026, 12, 25), null, null, null, null);
        Event outro = Event.create("Dentista", LocalDate.of(2026, 12, 25), null, null, null, null);
        AssistantCommand c = run("desmarque a reunião com a empresa", outro, reuniao);
        assertEquals(Action.DELETE, c.action());
        assertEquals(reuniao.id(), c.eventId());
    }

    @Test
    void alteraDataEHorario() {
        Event reuniao = Event.create("Reunião com a empresa", LocalDate.of(2026, 12, 25), null, null, null, null);
        AssistantCommand c = run("mude a reunião para dia 26 às 10h", reuniao);
        assertEquals(Action.UPDATE, c.action());
        assertEquals(reuniao.id(), c.eventId());
        assertEquals(LocalDate.of(2026, 12, 26), c.date());
        assertEquals(LocalTime.of(10, 0), c.startTime());
    }

    @Test
    void conversaSemRelacaoComAgenda() {
        assertEquals(Action.NONE, run("olá, tudo bem?").action());
    }
}
