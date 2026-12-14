package org.ozim.db.internal.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.ozim.db.api.index.Tokenizer;
import org.ozim.db.api.index.TokenizerId;

/**
 * The built-in Unicode tokenizer selected by the full-text overloads that name no explicit
 * tokenizer.
 *
 * <p>Text is lowercased with {@link Locale#ROOT} and split on every code point that is
 * neither a letter nor a digit. The engine never passes {@code null} to a tokenizer; a null
 * document is {@code UNKNOWN} before tokenization is considered.</p>
 */
final class UnicodeTokenizer implements Tokenizer {

    static final UnicodeTokenizer INSTANCE = new UnicodeTokenizer();
    static final TokenizerId ID = TokenizerId.of("unicode");

    private UnicodeTokenizer() {
    }

    @Override
    public TokenizerId id() {
        return ID;
    }

    @Override
    public List<String> tokenize(String text) {
        if (text == null) {
            throw new IllegalArgumentException("Text cannot be null");
        }
        String lowered = text.toLowerCase(Locale.ROOT);
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        lowered.codePoints()
                .forEach(
                        codePoint -> {
                            if (Character.isLetterOrDigit(codePoint)) {
                                current.appendCodePoint(codePoint);
                            } else if (current.length() > 0) {
                                tokens.add(current.toString());
                                current.setLength(0);
                            }
                        });
        if (current.length() > 0) {
            tokens.add(current.toString());
        }
        return List.copyOf(tokens);
    }
}
