package org.ozim.db.internal.engine;

import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Period;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.ozim.db.api.Oid;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.QueryException;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.index.Tokenizer;
import org.ozim.db.api.index.TokenizerId;
import org.ozim.db.api.internal.ApiInternals;
import org.ozim.db.api.internal.PredicateNode;
import org.ozim.db.api.internal.RawAccessorToken;
import org.ozim.db.api.query.FieldRef;
import org.ozim.db.api.query.Predicate;
import org.ozim.db.api.query.Sort;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaType;
import org.ozim.db.internal.schema.accessor.AccessorNormalizer;
import org.ozim.db.internal.schema.accessor.AccessorToken;
import org.ozim.db.internal.schema.runtime.ClassBinding;
import org.ozim.db.internal.schema.runtime.FieldBinding;

/**
 * Eager binding of public query construction values against one pinned schema generation.
 *
 * <p>{@code FieldRef} handles carry only the raw accessor token captured at construction.
 * Binding resolves that token against the exact registered owner class hierarchy (never by
 * ambient class loading and never by invoking an accessor), matches the resolved method
 * against the runtime binding's registered accessor methods, and converts comparison
 * operands to their persisted intermediate forms. Every failure is a {@link QueryException}
 * raised by {@code where(...)}, {@code orderBy(...)}, or index-definition construction,
 * before any execution.</p>
 */
final class QueryBinding {

    /** One field reference resolved to its exact durable identity in this generation. */
    record BoundField(FieldId fieldId, FieldDescriptor descriptor, FieldBinding binding) {}

    /**
     * One sort key resolved to its exact durable identity.
     *
     * @param fieldId the bound field identity
     * @param type the pinned persisted field type
     * @param direction the sort direction
     */
    record BoundSort(FieldId fieldId, SchemaType type, Sort.Direction direction) {}

    private final Class<?> owner;
    private final ClassId classId;
    private final ClassBinding binding;
    private final SchemaDescriptor descriptor;
    private final Map<TokenizerId, Tokenizer> tokenizers;
    private final Function<Object, Oid> attachedOidOf;
    private final TransactionId snapshotTransactionId;
    private final Path directory;
    private final UUID databaseUuid;

    QueryBinding(
            Class<?> owner,
            ClassId classId,
            ClassBinding binding,
            SchemaDescriptor descriptor,
            Map<TokenizerId, Tokenizer> tokenizers,
            Function<Object, Oid> attachedOidOf,
            TransactionId snapshotTransactionId,
            Path directory,
            UUID databaseUuid) {
        this.owner = owner;
        this.classId = classId;
        this.binding = binding;
        this.descriptor = descriptor;
        this.tokenizers = tokenizers;
        this.attachedOidOf = attachedOidOf;
        this.snapshotTransactionId = snapshotTransactionId;
        this.directory = directory;
        this.databaseUuid = databaseUuid;
    }

    /** Binds one public predicate tree to a bound predicate tree. */
    BoundPredicate bindPredicate(Predicate<?> predicate, String operation) {
        PredicateNode node;
        try {
            node = ApiInternals.predicateNode(predicate);
        } catch (IllegalStateException failure) {
            throw new QueryException(
                    ErrorCode.INVALID_QUERY,
                    operation,
                    "The predicate was not created through the public query API; build it with "
                            + "FieldRef or Predicate factory methods",
                    failure);
        }
        return bindNode(node, operation);
    }

    /** Binds one sort key. */
    BoundSort bindSort(Sort<?> sort, String operation) {
        BoundField field = bindField(sort.field(), operation);
        if (!PersistedComparators.isOrderedEligible(field.descriptor().type())) {
            throw incompatible(
                    operation,
                    field.descriptor(),
                    "Sorting by field " + field.descriptor().name() + " of " + owner.getTypeName()
                            + " requires an ordered-eligible persisted type but the field is "
                            + field.descriptor().type(),
                    null);
        }
        return new BoundSort(field.fieldId(), field.descriptor().type(), sort.direction());
    }

    private BoundPredicate bindNode(PredicateNode node, String operation) {
        if (node instanceof PredicateNode.Comparison comparison) {
            return bindComparison(comparison, operation);
        }
        if (node instanceof PredicateNode.NullTest nullTest) {
            BoundField field = bindField(nullTest.field(), operation);
            return new BoundPredicate.NullTest(field.fieldId(), nullTest.expectNull());
        }
        if (node instanceof PredicateNode.FullText fullText) {
            return bindFullText(fullText, operation);
        }
        if (node instanceof PredicateNode.Not not) {
            return new BoundPredicate.Not(bindNode(not.operand(), operation));
        }
        if (node instanceof PredicateNode.Junction junction) {
            return new BoundPredicate.Junction(
                    bindNode(junction.left(), operation),
                    bindNode(junction.right(), operation),
                    junction.and());
        }
        throw new IllegalStateException("Unknown predicate node: " + node);
    }

    private BoundPredicate bindComparison(PredicateNode.Comparison comparison, String operation) {
        BoundField field = bindField(comparison.field(), operation);
        boolean range = switch (comparison.operator()) {
            case "gt", "ge", "lt", "le" -> true;
            case "eq", "ne" -> false;
            default -> throw new IllegalStateException("Unknown operator " + comparison.operator());
        };
        if (range && !PersistedComparators.isOrderedEligible(field.descriptor().type())) {
            throw incompatible(
                    operation,
                    field.descriptor(),
                    "The range operation " + comparison.operator() + " on field "
                            + field.descriptor().name() + " of " + owner.getTypeName()
                            + " requires an ordered-eligible persisted type but the field is "
                            + field.descriptor().type(),
                    null);
        }
        IRValue operand = toOperand(comparison.expected(), field, operation);
        return new BoundPredicate.Comparison(
                field.fieldId(), field.descriptor().type(), comparison.operator(), operand);
    }

    private BoundPredicate bindFullText(PredicateNode.FullText fullText, String operation) {
        BoundField field = bindField(fullText.field(), operation);
        if (field.descriptor().type() != SchemaType.SimpleType.STRING) {
            throw incompatible(
                    operation,
                    field.descriptor(),
                    "Full-text predicates require a persisted STRING field but field "
                            + field.descriptor().name() + " of " + owner.getTypeName() + " is "
                            + field.descriptor().type(),
                    null);
        }
        Tokenizer tokenizer = resolveTokenizer(fullText.tokenizer(), operation);
        Set<String> tokens = new LinkedHashSet<>();
        for (String term : fullText.terms()) {
            List<String> termTokens;
            try {
                termTokens = tokenizer.tokenize(term);
            } catch (RuntimeException failure) {
                throw new QueryException(
                        ErrorCode.INVALID_QUERY,
                        operation,
                        "The tokenizer " + tokenizer.id() + " failed to tokenize a query term",
                        failure);
            }
            if (termTokens == null || termTokens.isEmpty()) {
                throw new QueryException(
                        ErrorCode.INVALID_QUERY,
                        operation,
                        "Full-text term \"" + term + "\" tokenizes to zero tokens");
            }
            for (String token : termTokens) {
                if (token == null) {
                    throw new QueryException(
                            ErrorCode.INVALID_QUERY, operation, "The tokenizer returned a null token");
                }
                tokens.add(token);
            }
        }
        return new BoundPredicate.FullText(
                field.fieldId(), tokenizer, List.copyOf(tokens), fullText.allTerms());
    }

    private Tokenizer resolveTokenizer(Tokenizer supplied, String operation) {
        if (supplied == null) {
            return UnicodeTokenizer.INSTANCE;
        }
        TokenizerId id;
        try {
            id = supplied.id();
        } catch (RuntimeException failure) {
            throw new QueryException(
                    ErrorCode.INVALID_QUERY, operation, "The query tokenizer identity is unavailable", failure);
        }
        if (id == null) {
            throw new QueryException(
                    ErrorCode.INVALID_QUERY, operation, "The query tokenizer identity cannot be null");
        }
        Tokenizer registered = tokenizers.get(id);
        if (registered == null) {
            throw new QueryException(
                    ErrorCode.INVALID_QUERY,
                    operation,
                    "The tokenizer " + id + " is not registered with this database; register it "
                            + "with DatabaseBuilder.tokenizer(...) before querying");
        }
        return registered;
    }

    /** Returns the pinned persisted type of one bound field identity, or {@code null} when absent. */
    SchemaType fieldTypeOf(FieldId fieldId) {
        for (FieldDescriptor candidate : descriptor.fields()) {
            if (candidate.fieldId().equals(fieldId)) {
                return candidate.type();
            }
        }
        return null;
    }

    /** Resolves one field reference to its exact FieldId in this pinned generation. */
    BoundField bindField(FieldRef<?, ?> field, String operation) {
        RawAccessorToken raw;
        try {
            raw = ApiInternals.fieldRefToken(field);
        } catch (IllegalStateException failure) {
            throw new QueryException(
                    ErrorCode.UNSUPPORTED_FIELD_ACCESSOR,
                    operation,
                    "The field reference was not created by FieldRef.field(...); build it with a "
                            + "direct instance method reference such as Person::name",
                    failure);
        }
        return bindFieldToken(raw, operation);
    }

    /** Resolves one captured accessor token to its exact FieldId in this pinned generation. */
    BoundField bindFieldToken(RawAccessorToken raw, String operation) {
        AccessorToken token = new AccessorToken(
                raw.implementationClass(),
                raw.methodName(),
                raw.methodSignature(),
                raw.instantiatedMethodType(),
                raw.invocationKind(),
                raw.capturedCount(),
                raw.capturingClass());
        java.lang.reflect.Method resolved;
        try {
            resolved = AccessorNormalizer.resolveMethod(owner, token, operation);
        } catch (SchemaException failure) {
            throw new QueryException(
                    failure.code(),
                    operation,
                    failure.getMessage() + " (owner " + owner.getTypeName() + ")",
                    failure.getCause());
        }
        List<FieldBinding> matches = new ArrayList<>();
        for (FieldBinding candidate : binding.fields().values()) {
            if (resolved.equals(candidate.accessorMethod())) {
                matches.add(candidate);
            }
        }
        if (matches.isEmpty()) {
            throw new QueryException(
                    ErrorCode.FIELD_NOT_PERSISTED,
                    operation,
                    new QueryException.Context(owner, null),
                    "The accessor " + resolved.getName() + " of " + owner.getTypeName()
                            + " does not resolve to a persisted field in schema version "
                            + descriptor.schemaVersion()
                            + "; derived, transient, and removed accessors are not queryable",
                    null);
        }
        if (matches.size() > 1) {
            throw new QueryException(
                    ErrorCode.AMBIGUOUS_FIELD_BINDING,
                    operation,
                    "The accessor " + resolved.getName() + " of " + owner.getTypeName()
                            + " matches more than one persisted field; the binding is ambiguous",
                    null);
        }
        FieldBinding matched = matches.get(0);
        for (FieldDescriptor candidate : descriptor.fields()) {
            if (candidate.fieldId().equals(matched.fieldId())) {
                return new BoundField(matched.fieldId(), candidate, matched);
            }
        }
        throw new QueryException(
                ErrorCode.FIELD_NOT_PERSISTED,
                operation,
                new QueryException.Context(owner, matched.fieldId()),
                "The accessor " + resolved.getName() + " binds to Field ID " + matched.fieldId()
                        + " which is absent from schema version " + descriptor.schemaVersion(),
                null);
    }

    // ---------- operand conversion ----------

    private IRValue toOperand(Object value, BoundField field, String operation) {
        FieldDescriptor fieldDescriptor = field.descriptor();
        if (fieldDescriptor.adapterId() != null) {
            if (field.binding().adapter() == null) {
                throw incompatible(
                        operation,
                        fieldDescriptor,
                        "Field " + fieldDescriptor.name() + " of " + owner.getTypeName()
                                + " is adapter-backed but no executable adapter is bound in this snapshot",
                        null);
            }
            IRValue encoded;
            try {
                @SuppressWarnings("unchecked")
                org.ozim.db.api.adapter.TypeAdapter<Object> adapter =
                        (org.ozim.db.api.adapter.TypeAdapter<Object>) field.binding().adapter();
                encoded = adapter.encode(value);
            } catch (RuntimeException failure) {
                throw incompatible(
                        operation,
                        fieldDescriptor,
                        "The adapter of field " + fieldDescriptor.name() + " cannot encode the "
                                + "comparison operand: " + failure.getMessage(),
                        failure);
            }
            if (encoded == null) {
                throw incompatible(
                        operation,
                        fieldDescriptor,
                        "The adapter of field " + fieldDescriptor.name() + " encoded the operand to null",
                        null);
            }
            return encoded;
        }
        return convert(value, fieldDescriptor.type(), fieldDescriptor, operation);
    }

    private IRValue convert(Object value, SchemaType type, FieldDescriptor field, String operation) {
        if (value == null) {
            return IRValue.NullValue.INSTANCE;
        }
        if (type instanceof SchemaType.PrimitiveType primitive) {
            return convertPrimitive(value, primitive.name(), field, operation);
        }
        if (type instanceof SchemaType.BoxedType boxed) {
            return convertPrimitive(value, boxed.name(), field, operation);
        }
        if (type instanceof SchemaType.SimpleType simple) {
            return convertSimple(value, simple, field, operation);
        }
        if (type instanceof SchemaType.ReferenceType) {
            Oid oid = attachedOidOf.apply(value);
            if (oid == null) {
                throw EngineFailures.ambiguousAttachment(
                        operation,
                        directory,
                        databaseUuid,
                        snapshotTransactionId,
                        null,
                        "the reference comparison operand is not attached to this transaction or "
                                + "session under exactly one OID; load or persist the exact instance first");
            }
            return new IRValue.OidReference(oid);
        }
        if (type instanceof SchemaType.ArrayType arrayType) {
            return convertArray(value, arrayType.element(), field, operation);
        }
        if (type instanceof SchemaType.ListType listType) {
            if (!(value instanceof List<?> list)) {
                throw incompatible(operation, field, kindMismatch(value, "List"), null);
            }
            List<IRValue> elements = new ArrayList<>(list.size());
            for (Object element : list) {
                elements.add(convert(element, listType.element(), field, operation));
            }
            return new IRValue.ListValue(elements);
        }
        if (type instanceof SchemaType.SetType setType) {
            if (!(value instanceof Set<?> set)) {
                throw incompatible(operation, field, kindMismatch(value, "Set"), null);
            }
            Set<IRValue> elements = new LinkedHashSet<>();
            for (Object element : set) {
                elements.add(convert(element, setType.element(), field, operation));
            }
            return new IRValue.SetValue(elements);
        }
        if (type instanceof SchemaType.MapType mapType) {
            if (!(value instanceof Map<?, ?> map)) {
                throw incompatible(operation, field, kindMismatch(value, "Map"), null);
            }
            Map<IRValue, IRValue> entries = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                entries.put(
                        convert(entry.getKey(), mapType.key(), field, operation),
                        convert(entry.getValue(), mapType.value(), field, operation));
            }
            return new IRValue.MapValue(entries);
        }
        if (type instanceof SchemaType.OptionalType optionalType) {
            if (!(value instanceof Optional<?> optional)) {
                throw incompatible(operation, field, kindMismatch(value, "Optional"), null);
            }
            IRValue inner = optional.isPresent()
                    ? convert(optional.get(), optionalType.value(), field, operation)
                    : IRValue.NullValue.INSTANCE;
            return new IRValue.OptionalValue(inner);
        }
        throw incompatible(operation, field, "Unsupported persisted type " + type, null);
    }

    private IRValue convertArray(Object value, SchemaType element, FieldDescriptor field, String operation) {
        if (!value.getClass().isArray()) {
            throw incompatible(operation, field, kindMismatch(value, "array"), null);
        }
        int length = Array.getLength(value);
        List<IRValue> elements = new ArrayList<>(length);
        for (int index = 0; index < length; index++) {
            elements.add(convert(Array.get(value, index), element, field, operation));
        }
        return new IRValue.ArrayValue(elements);
    }

    private IRValue convertPrimitive(Object value, String kind, FieldDescriptor field, String operation) {
        return switch (kind) {
            case "BOOLEAN" -> new IRValue.BooleanValue(require(value, Boolean.class, field, operation));
            case "BYTE" -> new IRValue.IntegralValue(
                    IRValue.IntegralWidth.BYTE, integralInRange(value, Byte.MIN_VALUE, Byte.MAX_VALUE, field, operation));
            case "SHORT" -> new IRValue.IntegralValue(
                    IRValue.IntegralWidth.SHORT, integralInRange(value, Short.MIN_VALUE, Short.MAX_VALUE, field, operation));
            case "INT" -> new IRValue.IntegralValue(
                    IRValue.IntegralWidth.INT, integralInRange(value, Integer.MIN_VALUE, Integer.MAX_VALUE, field, operation));
            case "LONG" -> new IRValue.IntegralValue(
                    IRValue.IntegralWidth.LONG, integralValue(value, field, operation));
            case "CHAR", "CHARACTER" -> new IRValue.IntegralValue(
                    IRValue.IntegralWidth.CHAR, require(value, Character.class, field, operation));
            case "FLOAT" -> new IRValue.FloatingValue(
                    IRValue.FloatingWidth.FLOAT, require(value, Float.class, field, operation));
            case "DOUBLE" -> new IRValue.FloatingValue(
                    IRValue.FloatingWidth.DOUBLE, require(value, Double.class, field, operation));
            default -> throw incompatible(operation, field, "Unknown primitive kind " + kind, null);
        };
    }

    private IRValue convertSimple(Object value, SchemaType.SimpleType simple, FieldDescriptor field, String operation) {
        return switch (simple) {
            case STRING -> new IRValue.StringValue(require(value, String.class, field, operation));
            case BIG_DECIMAL -> new IRValue.DecimalValue(
                    IRValue.DecimalKind.BIG_DECIMAL, require(value, BigDecimal.class, field, operation));
            case BIG_INTEGER -> new IRValue.DecimalValue(
                    IRValue.DecimalKind.BIG_INTEGER, require(value, BigInteger.class, field, operation));
            case UUID -> new IRValue.UuidValue(require(value, UUID.class, field, operation));
            case BYTE_ARRAY -> new IRValue.BytesValue(require(value, byte[].class, field, operation));
            case ENUM -> convertEnum(value, field, operation);
            case INSTANT -> new IRValue.TemporalValue(
                    IRValue.TemporalKind.INSTANT, require(value, Instant.class, field, operation));
            case DURATION -> new IRValue.TemporalValue(
                    IRValue.TemporalKind.DURATION, require(value, Duration.class, field, operation));
            case PERIOD -> new IRValue.TemporalValue(
                    IRValue.TemporalKind.PERIOD, require(value, Period.class, field, operation));
            case LOCAL_DATE -> new IRValue.TemporalValue(
                    IRValue.TemporalKind.LOCAL_DATE, require(value, LocalDate.class, field, operation));
            case LOCAL_DATE_TIME -> new IRValue.TemporalValue(
                    IRValue.TemporalKind.LOCAL_DATE_TIME, require(value, LocalDateTime.class, field, operation));
            case LOCAL_TIME -> new IRValue.TemporalValue(
                    IRValue.TemporalKind.LOCAL_TIME, require(value, LocalTime.class, field, operation));
            case OFFSET_DATE_TIME -> new IRValue.TemporalValue(
                    IRValue.TemporalKind.OFFSET_DATE_TIME, require(value, OffsetDateTime.class, field, operation));
            case OFFSET_TIME -> new IRValue.TemporalValue(
                    IRValue.TemporalKind.OFFSET_TIME, require(value, OffsetTime.class, field, operation));
            case ZONED_DATE_TIME -> new IRValue.TemporalValue(
                    IRValue.TemporalKind.ZONED_DATE_TIME, require(value, ZonedDateTime.class, field, operation));
            case ZONE_ID -> new IRValue.TemporalValue(
                    IRValue.TemporalKind.ZONE_ID, require(value, ZoneId.class, field, operation));
            case ZONE_OFFSET -> new IRValue.TemporalValue(
                    IRValue.TemporalKind.ZONE_OFFSET, require(value, ZoneOffset.class, field, operation));
            default -> throw incompatible(
                    operation, field, "Persisted type " + simple + " cannot be a comparison operand", null);
        };
    }

    private IRValue convertEnum(Object value, FieldDescriptor field, String operation) {
        if (!(value instanceof Enum<?> enumValue)) {
            throw incompatible(operation, field, kindMismatch(value, "enum constant"), null);
        }
        if (!field.enumNames().contains(enumValue.name())) {
            throw incompatible(
                    operation,
                    field,
                    "Enum constant " + enumValue.name() + " is not in the persisted vocabulary of field "
                            + field.name(),
                    null);
        }
        return new IRValue.EnumValue(enumValue.name());
    }

    private long integralValue(Object value, FieldDescriptor field, String operation) {
        if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) {
            return ((Number) value).longValue();
        }
        throw incompatible(operation, field, kindMismatch(value, "integral number"), null);
    }

    private long integralInRange(Object value, long min, long max, FieldDescriptor field, String operation) {
        long converted = integralValue(value, field, operation);
        if (converted < min || converted > max) {
            throw incompatible(
                    operation, field, "Operand value " + converted + " is outside the persisted range", null);
        }
        return converted;
    }

    private <T> T require(Object value, Class<T> expected, FieldDescriptor field, String operation) {
        if (!expected.isInstance(value)) {
            throw incompatible(
                    operation,
                    field,
                    "Operand of type " + value.getClass().getTypeName() + " does not match persisted type "
                            + field.type() + " of field " + field.name(),
                    null);
        }
        return expected.cast(value);
    }

    private String kindMismatch(Object value, String expected) {
        return "Operand of type " + value.getClass().getTypeName() + " is not a " + expected;
    }

    private QueryException incompatible(
            String operation, FieldDescriptor field, String message, Throwable cause) {
        return new QueryException(
                ErrorCode.INCOMPATIBLE_FIELD_TYPE,
                operation,
                new QueryException.Context(owner, field.fieldId()),
                message,
                cause);
    }
}
