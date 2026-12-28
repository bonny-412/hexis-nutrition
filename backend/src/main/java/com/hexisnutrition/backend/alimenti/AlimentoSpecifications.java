package com.hexisnutrition.backend.alimenti;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import com.hexisnutrition.backend.sicurezza.TestoLike;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

public final class AlimentoSpecifications {

    /** Forme e specie che di rado si cercano: a parità di pertinenza vanno dopo ("latte" → prima quello di vacca, non il condensato o di bufala). */
    private static final List<String> INSOLITI = List.of("condensat", "concentrat", "in polvere", "liofilizzat", "disidratat", "evaporat",
            "di bufala", "di capra", "di pecora", "di anatra");

    private AlimentoSpecifications() {
    }

    public static Specification<Alimento> visibilePer(UUID professionistaId) {
        return (root, query, cb) -> cb.or(
                cb.isNull(root.get("professionistaId")),
                cb.equal(root.get("professionistaId"), professionistaId));
    }

    /** Ogni parola cercata deve trovarsi nel nome o nella categoria, in qualsiasi ordine ("pollo petto"). */
    public static Specification<Alimento> conRicerca(String ricerca) {
        return Specification.allOf(TestoLike.parole(ricerca).stream().map(AlimentoSpecifications::conParola).toList());
    }

    private static Specification<Alimento> conParola(String parola) {
        String pattern = "%" + parola + "%";
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get("nome")), pattern, TestoLike.ESCAPE),
                cb.like(cb.lower(root.get("categoria")), pattern, TestoLike.ESCAPE));
    }

    /**
     * Ordina per pertinenza rispetto alla ricerca ("pasta" → prima le paste, non Focaccia o Friselle trovate per categoria):
     * 0 nome che inizia col testo intero, 1 nome che inizia con una delle parole cercate e le contiene tutte come inizio
     * di parola ("pollo petto" → "Pollo, petto, senza pelle"), 2 tutte come inizio di parola, 3 tutte dentro il nome,
     * 4 almeno una trovata solo nella categoria.
     * A parità, prima gli alimenti già usati nei piani, poi quelli comuni (vedi INSOLITI), poi per nome.
     * Non filtra nulla. Nella query di conteggio l'ordine non serve (e non è ammesso), quindi lì non si imposta.
     */
    public static Specification<Alimento> ordinataPerPertinenza(String ricerca, List<UUID> usati) {
        String testo = TestoLike.letterale(ricerca.strip().toLowerCase());
        List<String> parole = TestoLike.parole(ricerca);
        return (root, query, cb) -> {
            if (!Long.class.equals(query.getResultType()) && !long.class.equals(query.getResultType())) {
                Expression<String> nome = cb.lower(root.get("nome"));
                Expression<Integer> punteggio = cb.<Integer>selectCase()
                        .when(cb.like(nome, testo + "%", TestoLike.ESCAPE), 0)
                        .when(cb.and(
                                cb.or(perOgni(parole, p -> cb.like(nome, p + "%", TestoLike.ESCAPE))),
                                cb.and(perOgni(parole, p -> inizioDiParola(cb, nome, p)))), 1)
                        .when(cb.and(perOgni(parole, p -> inizioDiParola(cb, nome, p))), 2)
                        .when(cb.and(perOgni(parole, p -> cb.like(nome, "%" + p + "%", TestoLike.ESCAPE))), 3)
                        .otherwise(4);
                Expression<Integer> insolito = cb.<Integer>selectCase()
                        .when(cb.or(perOgni(INSOLITI, l -> cb.like(nome, "%" + l + "%"))), 1).otherwise(0);
                List<Order> ordine = new ArrayList<>(List.of(cb.asc(punteggio)));
                if (!usati.isEmpty()) {
                    ordine.add(cb.asc(cb.<Integer>selectCase().when(root.get("id").in(usati), 0).otherwise(1)));
                }
                ordine.add(cb.asc(insolito));
                ordine.add(cb.asc(root.get("nome")));
                query.orderBy(ordine);
            }
            return cb.conjunction();
        };
    }

    private static Predicate[] perOgni(List<String> parole, Function<String, Predicate> condizione) {
        return parole.stream().map(condizione).toArray(Predicate[]::new);
    }

    private static Predicate inizioDiParola(CriteriaBuilder cb, Expression<String> nome, String parola) {
        return cb.or(
                cb.like(nome, parola + "%", TestoLike.ESCAPE),
                cb.like(nome, "% " + parola + "%", TestoLike.ESCAPE),
                cb.like(nome, "%," + parola + "%", TestoLike.ESCAPE),
                cb.like(nome, "%(" + parola + "%", TestoLike.ESCAPE));
    }

    /** Ordine per nome quando "pertinenza" è chiesta senza testo di ricerca. */
    public static Specification<Alimento> ordinataPerNome() {
        return (root, query, cb) -> {
            if (!Long.class.equals(query.getResultType()) && !long.class.equals(query.getResultType())) {
                query.orderBy(cb.asc(root.get("nome")));
            }
            return cb.conjunction();
        };
    }

    public static Specification<Alimento> soloBda() {
        return (root, query, cb) -> cb.isNull(root.get("professionistaId"));
    }

    public static Specification<Alimento> soloPersonalizzati() {
        return (root, query, cb) -> cb.isNotNull(root.get("professionistaId"));
    }
}
