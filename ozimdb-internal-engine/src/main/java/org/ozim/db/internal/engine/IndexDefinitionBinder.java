package org.ozim.db.internal.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.QueryException;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.index.IndexDefinition;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.index.IndexKind;
import org.ozim.db.api.index.IndexId;
import org.ozim.db.api.index.Tokenizer;
import org.ozim.db.api.index.TokenizerId;
import org.ozim.db.api.internal.ApiInternals;
import org.ozim.db.api.internal.RawAccessorToken;
import org.ozim.db.api.query.FieldAccessor;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaType;
import org.ozim.db.internal.schema.runtime.ClassBinding;

/**
 * Eager binding and validation of one index definition inside its defining
 * write transaction.
 *
 * <p>Binding is equivalent to query binding: each declared accessor is captured
 * and resolved against the exact registered owner in the transaction's staged
 * schema generation, then matched to its persisted field. Validation then
 * applies the fixed eligibility rules — ordered kinds require ordered-eligible
 * persisted types with distinct fields, full text requires a persisted
 * {@code STRING} field — before any Index ID is allocated or anything is staged,
 * so a rejected definition publishes nothing. Every failure is a
 * {@link SchemaException}: {@code INVALID_INDEX_DEFINITION} for eligibility,
 * arity, distinctness, and tokenizer failures, with the binding codes
 * ({@code FIELD_NOT_PERSISTED}, {@code AMBIGUOUS_FIELD_BINDING},
 * {@code UNSUPPORTED_FIELD_ACCESSOR}, {@code MODULE_NOT_OPEN},
 * {@code CLASS_NOT_REGISTERED}) preserved from the binding phase.</p>
 */
final class IndexDefinitionBinder {

    private static final String OPERATION = "define";

    private IndexDefinitionBinder() {
    }

    /** A validated definition shape awaiting its allocated Index ID. */
    record BoundDefinition(ClassId classId, IndexKind kind, List<org.ozim.db.api.schema.FieldId> fieldIds,
            TokenizerId tokenizerId) {
        IndexDescriptor withId(IndexId indexId) {
            return new IndexDescriptor(indexId, classId, kind, fieldIds, tokenizerId);
        }
    }

    static BoundDefinition bind(EngineWriteTransaction transaction, IndexDefinition<?> definition) {
        Class<?> owner = ApiInternals.indexDefinitionType(definition);
        ClassId classId = transaction.resolveClassId(owner);
        if (classId == null) {
            throw EngineFailures.classNotRegistered(OPERATION, owner);
        }
        ClassBinding binding = transaction.binding(classId);
        SchemaDescriptor descriptor = transaction.descriptor(classId, transaction.currentVersion(classId));
        if (binding == null || descriptor == null) {
            throw EngineFailures.classNotRegistered(OPERATION, owner);
        }
        QueryBinding binder = new QueryBinding(
                owner,
                classId,
                binding,
                descriptor,
                transaction.database().tokenizers(),
                transaction::identityOidOf,
                transaction.id(),
                transaction.database().directory(),
                transaction.database().databaseUuid());
        IndexKind kind = ApiInternals.indexDefinitionKind(definition);
        List<FieldAccessor<?, ?>> accessors = ApiInternals.indexDefinitionFields(definition);
        List<QueryBinding.BoundField> fields = new ArrayList<>(accessors.size());
        for (FieldAccessor<?, ?> accessor : accessors) {
            fields.add(bindAccessor(binder, accessor));
        }
        return switch (kind) {
            case SINGLE_FIELD -> bindOrdered(transaction, classId, kind, fields, null);
            case COMPOSITE -> bindComposite(transaction, classId, fields);
            case FULL_TEXT -> bindFullText(transaction, classId, fields,
                    ApiInternals.indexDefinitionTokenizer(definition));
        };
    }

    private static QueryBinding.BoundField bindAccessor(QueryBinding binder, FieldAccessor<?, ?> accessor) {
        RawAccessorToken raw = ApiInternals.captureAccessor(accessor, OPERATION);
        try {
            return binder.bindFieldToken(raw, OPERATION);
        } catch (QueryException failure) {
            throw new SchemaException(failure.code(), OPERATION, failure.getMessage(), failure);
        }
    }

    private static BoundDefinition bindOrdered(
            EngineWriteTransaction transaction, ClassId classId, IndexKind kind,
            List<QueryBinding.BoundField> fields, TokenizerId tokenizerId) {
        if (fields.size() != 1) {
            throw invalidDefinition("A single-field index requires exactly one field");
        }
        requireEligible(fields.get(0));
        return new BoundDefinition(classId, kind, List.of(fields.get(0).fieldId()), tokenizerId);
    }

    private static BoundDefinition bindComposite(
            EngineWriteTransaction transaction, ClassId classId, List<QueryBinding.BoundField> fields) {
        if (fields.size() < 2 || fields.size() > 32) {
            throw invalidDefinition("A composite index requires 2 through 32 fields");
        }
        Set<org.ozim.db.api.schema.FieldId> distinct = new HashSet<>();
        List<org.ozim.db.api.schema.FieldId> fieldIds = new ArrayList<>(fields.size());
        for (QueryBinding.BoundField field : fields) {
            if (!distinct.add(field.fieldId())) {
                throw invalidDefinition(
                        "Composite index fields must be distinct but Field ID " + field.fieldId() + " repeats");
            }
            requireEligible(field);
            fieldIds.add(field.fieldId());
        }
        return new BoundDefinition(classId, IndexKind.COMPOSITE, List.copyOf(fieldIds), null);
    }

    private static BoundDefinition bindFullText(
            EngineWriteTransaction transaction, ClassId classId, List<QueryBinding.BoundField> fields,
            Tokenizer supplied) {
        if (fields.size() != 1) {
            throw invalidDefinition("A full-text index requires exactly one field");
        }
        QueryBinding.BoundField field = fields.get(0);
        if (field.descriptor().type() != SchemaType.SimpleType.STRING) {
            throw invalidDefinition(
                    "A full-text index requires a persisted STRING field but field " + field.descriptor().name()
                            + " is " + field.descriptor().type());
        }
        TokenizerId tokenizerId;
        if (supplied == null) {
            tokenizerId = UnicodeTokenizer.ID;
        } else {
            TokenizerId suppliedId;
            try {
                suppliedId = supplied.id();
            } catch (RuntimeException failure) {
                throw new SchemaException(ErrorCode.INVALID_INDEX_DEFINITION, OPERATION,
                        "The full-text tokenizer identity is unavailable", failure);
            }
            if (suppliedId == null || !transaction.database().tokenizers().containsKey(suppliedId)) {
                throw invalidDefinition(
                        "The full-text tokenizer " + suppliedId + " is not registered with this database; "
                                + "register it with DatabaseBuilder.tokenizer(...) before defining the index");
            }
            tokenizerId = suppliedId;
        }
        return new BoundDefinition(classId, IndexKind.FULL_TEXT, List.of(field.fieldId()), tokenizerId);
    }

    private static void requireEligible(QueryBinding.BoundField field) {
        if (!PersistedComparators.isOrderedEligible(field.descriptor().type())) {
            throw invalidDefinition(
                    "Field " + field.descriptor().name() + " of persisted type " + field.descriptor().type()
                            + " is not eligible for an ordered index; only the fixed ordered-key types of the "
                            + "Index Key Type and Comparator Contract may be indexed");
        }
    }

    private static SchemaException invalidDefinition(String message) {
        return new SchemaException(ErrorCode.INVALID_INDEX_DEFINITION, OPERATION, message);
    }
}
