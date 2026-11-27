package org.ozim.db.api.index;

import java.util.Arrays;
import java.util.List;
import org.ozim.db.api.query.FieldAccessor;

/**
 * An immutable runtime index definition.
 *
 * <p>Foundation builders perform only null, shape, and composite-arity validation. Accessor
 * binding, persisted-type eligibility, and Field ID distinctness are validated when a write
 * transaction registers the definition.</p>
 *
 * @param <T> the owning model type
 */
public final class IndexDefinition<T> {

    private final Class<T> type;
    private final IndexKind kind;
    private final List<FieldAccessor<T, ?>> fields;
    private final Tokenizer tokenizer;

    private IndexDefinition(
            Class<T> type, IndexKind kind, List<FieldAccessor<T, ?>> fields, Tokenizer tokenizer) {
        this.type = type;
        this.kind = kind;
        this.fields = List.copyOf(fields);
        this.tokenizer = tokenizer;
    }

    /**
     * Starts an immutable builder for one model type.
     *
     * @param type the non-null model type
     * @param <T> the model type
     * @return a new builder
     * @throws IllegalArgumentException if {@code type} is null
     */
    public static <T> Builder<T> builder(Class<T> type) {
        return new Builder<>(type);
    }

    Class<T> type() {
        return type;
    }

    IndexKind kind() {
        return kind;
    }

    List<FieldAccessor<T, ?>> fields() {
        return fields;
    }

    Tokenizer tokenizer() {
        return tokenizer;
    }

    /**
     * An immutable index-definition builder. Each configuration method returns a new builder.
     *
     * @param <T> the owning model type
     */
    public static final class Builder<T> {

        private final Class<T> type;
        private final IndexKind kind;
        private final List<FieldAccessor<T, ?>> fields;
        private final Tokenizer tokenizer;

        private Builder(Class<T> type) {
            if (type == null) {
                throw new IllegalArgumentException("Index model type cannot be null");
            }
            this.type = type;
            this.kind = null;
            this.fields = List.of();
            this.tokenizer = null;
        }

        private Builder(
                Class<T> type,
                IndexKind kind,
                List<FieldAccessor<T, ?>> fields,
                Tokenizer tokenizer) {
            this.type = type;
            this.kind = kind;
            this.fields = fields;
            this.tokenizer = tokenizer;
        }

        /**
         * Configures a single-field index.
         *
         * @throws IllegalArgumentException if {@code field} is null
         */
        public Builder<T> singleField(FieldAccessor<T, ?> field) {
            if (field == null) {
                throw new IllegalArgumentException("Index field accessor cannot be null");
            }
            return new Builder<>(type, IndexKind.SINGLE_FIELD, List.of(field), null);
        }

        /**
         * Configures a composite index with 2 through 32 fields in declaration order.
         *
         * <p>The array is copied immediately. Distinct Field IDs and ordered-type eligibility are
         * checked later during catalog binding.</p>
         *
         * @throws IllegalArgumentException if the array is null, has fewer than 2 or more than 32
         *     elements, or contains a null accessor
         */
        @SafeVarargs
        public final Builder<T> composite(FieldAccessor<T, ?>... fields) {
            if (fields == null || fields.length < 2 || fields.length > 32) {
                throw new IllegalArgumentException("Composite indexes require 2 through 32 fields");
            }
            FieldAccessor<T, ?>[] copy = fields.clone();
            for (FieldAccessor<T, ?> field : copy) {
                if (field == null) {
                    throw new IllegalArgumentException("Index field accessor cannot be null");
                }
            }
            return new Builder<>(
                    type, IndexKind.COMPOSITE, List.copyOf(Arrays.asList(copy)), null);
        }

        /**
         * Configures a full-text index using the built-in tokenizer selected at catalog binding.
         *
         * @throws IllegalArgumentException if {@code field} is null
         */
        public Builder<T> fullText(FieldAccessor<T, String> field) {
            if (field == null) {
                throw new IllegalArgumentException("Index field accessor cannot be null");
            }
            return new Builder<>(type, IndexKind.FULL_TEXT, List.of(field), null);
        }

        /**
         * Configures a full-text index with an explicit tokenizer.
         *
         * @throws IllegalArgumentException if either argument is null
         */
        public Builder<T> fullText(FieldAccessor<T, String> field, Tokenizer tokenizer) {
            if (field == null || tokenizer == null) {
                throw new IllegalArgumentException(
                        "Full-text field and explicit tokenizer cannot be null");
            }
            return new Builder<>(type, IndexKind.FULL_TEXT, List.of(field), tokenizer);
        }

        /**
         * Builds an immutable definition.
         *
         * @throws IllegalArgumentException if no index shape has been configured
         */
        public IndexDefinition build() {
            if (kind == null || fields.isEmpty()) {
                throw new IllegalArgumentException("Index definition is incomplete");
            }
            return new IndexDefinition<>(type, kind, fields, tokenizer);
        }
    }
}
