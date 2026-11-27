package org.ozim.db.api.index;

import java.util.List;

/**
 * An explicit deterministic text-tokenization extension point.
 *
 * <p>Implementations return an immutable, null-free list and reject null input with
 * {@link IllegalArgumentException}. The engine invokes tokenizers explicitly; they are not
 * discovered through {@link java.util.ServiceLoader}.</p>
 */
public interface Tokenizer {

    /**
     * Returns the stable opaque identity of this tokenizer.
     *
     * @return the non-null tokenizer ID
     */
    TokenizerId id();

    /**
     * Tokenizes one non-null string deterministically.
     *
     * @param text the non-null text
     * @return an immutable list of tokens
     * @throws IllegalArgumentException if {@code text} is null
     */
    List<String> tokenize(String text);
}
