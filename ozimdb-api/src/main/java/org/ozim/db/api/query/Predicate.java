package org.ozim.db.api.query;

import org.ozim.db.api.exception.QueryException;
import org.ozim.db.api.index.Tokenizer;

/**
 * An immutable query predicate using SQL three-valued logic during execution.
 *
 * <p>This interface deliberately exposes no {@code test}, {@code describe}, or Java
 * {@link java.io.Serializable} capability. Predicates are bound and evaluated by the engine, not
 * by consumer callbacks.</p>
 *
 * @param <T> the model type
 */
public interface Predicate<T> {

    /**
     * Combines this predicate with another using logical {@code AND}.
     *
     * @throws QueryException if {@code other} is null
     */
    default Predicate<T> and(Predicate<? super T> other) {
        return Predicates.and(this, other);
    }

    /**
     * Combines this predicate with another using logical {@code OR}.
     *
     * @throws QueryException if {@code other} is null
     */
    default Predicate<T> or(Predicate<? super T> other) {
        return Predicates.or(this, other);
    }

    /**
     * Negates a predicate using logical {@code NOT}.
     *
     * @throws QueryException if {@code predicate} is null
     */
    static <T> Predicate<T> not(Predicate<? super T> predicate) {
        return Predicates.not(predicate);
    }

    /**
     * Creates a full-text predicate requiring every term, using the built-in tokenizer when the
     * predicate is bound by the engine.
     *
     * <p>Foundation construction copies and validates the term array, including the
     * built-in Unicode tokenizer's zero-token rule. Tokenizer catalog binding remains
     * an engine responsibility.</p>
     *
     * @throws QueryException if the term array is null or empty, or contains a null/empty term
     */
    static <T> Predicate<T> fullText(FieldRef<T, String> field, String... terms) {
        return Predicates.fullText(field, true, terms);
    }

    /**
     * Creates a full-text predicate requiring any term, using the built-in tokenizer when the
     * predicate is bound by the engine.
     *
     * @throws QueryException if the term array is null or empty, or contains a null/empty term
     */
    static <T> Predicate<T> fullTextAny(FieldRef<T, String> field, String... terms) {
        return Predicates.fullText(field, false, terms);
    }

    /**
     * Creates a full-text predicate requiring every term with an explicit tokenizer.
     *
     * @throws QueryException if the terms are null/empty, a term is null/empty, or a term
     *     tokenizes to zero tokens
     */
    static <T> Predicate<T> fullText(
            FieldRef<T, String> field, Tokenizer tokenizer, String... terms) {
        return Predicates.fullText(field, tokenizer, true, terms);
    }

    /**
     * Creates a full-text predicate requiring any term with an explicit tokenizer.
     *
     * @throws QueryException if the terms are null/empty, a term is null/empty, or a term
     *     tokenizes to zero tokens
     */
    static <T> Predicate<T> fullTextAny(
            FieldRef<T, String> field, Tokenizer tokenizer, String... terms) {
        return Predicates.fullText(field, tokenizer, false, terms);
    }
}
