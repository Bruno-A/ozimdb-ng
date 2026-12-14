package org.ozim.db.api.internal;

import java.util.List;
import org.ozim.db.api.index.IndexDefinition;
import org.ozim.db.api.index.IndexKind;
import org.ozim.db.api.index.Tokenizer;
import org.ozim.db.api.query.FieldAccessor;

/**
 * The implementation behind {@code ApiInternals}' index-definition accessors.
 *
 * <p>Index definitions keep their accepted surface (constructors and accessors
 * non-public); the engine reaches those members through {@code ApiInternals},
 * which delegates here. This type is package-private implementation detail of
 * the bridge, split out only to keep {@code ApiInternals} under the
 * source-size ceiling.</p>
 */
final class IndexDefinitionAccess {

    private IndexDefinitionAccess() {
    }

    static Class<?> indexDefinitionType(IndexDefinition<?> definition) {
        return (Class<?>) ApiInternals.call(IndexDefinition.class, definition, "type", Class.class);
    }

    static IndexKind indexDefinitionKind(IndexDefinition<?> definition) {
        return (IndexKind) ApiInternals.call(IndexDefinition.class, definition, "kind", IndexKind.class);
    }

    @SuppressWarnings("unchecked")
    static List<FieldAccessor<?, ?>> indexDefinitionFields(IndexDefinition<?> definition) {
        return (List<FieldAccessor<?, ?>>) ApiInternals.call(
                IndexDefinition.class, definition, "fields", List.class);
    }

    static Tokenizer indexDefinitionTokenizer(IndexDefinition<?> definition) {
        return (Tokenizer) ApiInternals.call(IndexDefinition.class, definition, "tokenizer", Tokenizer.class);
    }
}
