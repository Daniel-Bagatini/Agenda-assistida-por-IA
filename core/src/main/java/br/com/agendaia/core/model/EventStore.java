package br.com.agendaia.core.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Onde os eventos ficam guardados. No desktop é o SQLite local; no celular poderá ser outro banco. */
public interface EventStore {

    Optional<Event> find(String id);

    /** Insere ou atualiza (inclusive lápides de exclusão). */
    void save(Event event);

    /** Eventos não excluídos entre as datas, inclusive, em ordem cronológica. */
    List<Event> between(LocalDate from, LocalDate to);
}
