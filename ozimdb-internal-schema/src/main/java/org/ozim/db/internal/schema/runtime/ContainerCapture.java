package org.ozim.db.internal.schema.runtime;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.math.BigDecimal;
import java.math.BigInteger;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaType;
import org.ozim.db.internal.schema.codec.SchemaValueCodec;
import org.ozim.db.internal.schema.codec.SchemaValueCodecException;

/**
 * The structural-container rules of graph capture.
 *
 * <p>Active containers are tracked by reference identity so container-only
 * cycles fail with {@code UNSUPPORTED_GRAPH_CYCLE}; sets and maps are copied
 * defensively, verified against {@code LinkedHashSet}/{@code LinkedHashMap}
 * semantics, and canonicalized by their complete encoded bytes, with every
 * violation reported as {@code UNSUPPORTED_CONTAINER_VALUE}; array component
 * types are validated against the declared element type even for
 * zero-length arrays.</p>
 */
final class ContainerCapture {

    private ContainerCapture() {
    }

    static void enterContainer(
            GraphCapture.CaptureState state, Object container, ClassId owner, FieldDescriptor field) {
        if (!state.activeContainers.add(container)) {
            throw new SchemaException(
                    ErrorCode.UNSUPPORTED_GRAPH_CYCLE,
                    SchemaRuntime.CAPTURE,
                    new SchemaException.Context(null, owner, field.fieldId()),
                    "The structural container of field " + field.name()
                            + " contains itself through containers only; "
                            + "a cycle must contain a supported POJO shell",
                    null);
        }
    }

    static void exitContainer(GraphCapture.CaptureState state, Object container) {
        state.activeContainers.remove(container);
    }

    static SchemaException unsupportedContainer(
            ClassId owner, FieldDescriptor field, String message, Throwable cause) {
        return new SchemaException(
                ErrorCode.UNSUPPORTED_CONTAINER_VALUE,
                SchemaRuntime.CAPTURE,
                new SchemaException.Context(null, owner, field.fieldId()),
                message,
                cause);
    }

    static List<Object> copyListElements(List<?> source, ClassId owner, FieldDescriptor field) {
        try {
            List<Object> copy = new ArrayList<>();
            copy.addAll(source);
            return copy;
        } catch (RuntimeException exception) {
            throw unsupportedContainer(
                    owner, field,
                    "The list of field " + field.name() + " could not be read: " + exception.getMessage(),
                    exception);
        }
    }

    static List<Object> copySetElements(Set<?> source, ClassId owner, FieldDescriptor field) {
        final int reported;
        final List<Object> copy;
        try {
            reported = source.size();
            copy = new ArrayList<>();
            copy.addAll(source);
        } catch (RuntimeException exception) {
            throw unsupportedContainer(
                    owner, field,
                    "The set of field " + field.name() + " could not be read: " + exception.getMessage(),
                    exception);
        }
        if (copy.size() != reported) {
            throw unsupportedContainer(
                    owner, field,
                    "The set of field " + field.name() + " reports " + reported
                            + " elements but iteration produced " + copy.size(),
                    null);
        }
        final Set<Object> linked;
        try {
            linked = new LinkedHashSet<>(copy);
        } catch (RuntimeException exception) {
            throw unsupportedContainer(
                    owner, field,
                    "The set of field " + field.name() + " failed its equality contract: "
                            + exception.getMessage(),
                    exception);
        }
        if (linked.size() != copy.size()) {
            throw unsupportedContainer(
                    owner, field,
                    "The set of field " + field.name() + " loses entries under "
                            + "LinkedHashSet semantics; equal elements cannot both be members",
                    null);
        }
        return copy;
    }

    static List<Object[]> copyMapEntries(Map<?, ?> source, ClassId owner, FieldDescriptor field) {
        final int reported;
        final List<Object[]> copy = new ArrayList<>();
        try {
            reported = source.size();
            for (Map.Entry<?, ?> entry : source.entrySet()) {
                copy.add(new Object[] {entry.getKey(), entry.getValue()});
            }
        } catch (RuntimeException exception) {
            throw unsupportedContainer(
                    owner, field,
                    "The map of field " + field.name() + " could not be read: " + exception.getMessage(),
                    exception);
        }
        if (copy.size() != reported) {
            throw unsupportedContainer(
                    owner, field,
                    "The map of field " + field.name() + " reports " + reported
                            + " entries but iteration produced " + copy.size(),
                    null);
        }
        final Map<Object, Object> linked;
        try {
            linked = new LinkedHashMap<>();
            for (Object[] pair : copy) {
                linked.put(pair[0], pair[1]);
            }
        } catch (RuntimeException exception) {
            throw unsupportedContainer(
                    owner, field,
                    "The map of field " + field.name() + " failed its key equality contract: "
                            + exception.getMessage(),
                    exception);
        }
        if (linked.size() != copy.size()) {
            throw unsupportedContainer(
                    owner, field,
                    "The map of field " + field.name() + " loses entries under "
                            + "LinkedHashMap semantics; equal keys cannot both be present",
                    null);
        }
        return copy;
    }

    static IRValue.SetValue canonicalSet(List<IRValue> elements, ClassId owner, FieldDescriptor field) {
        List<Object[]> encoded = new ArrayList<>(elements.size());
        for (IRValue element : elements) {
            encoded.add(new Object[] {encodeCanonical(element, owner, field), element});
        }
        encoded.sort(Comparator.comparing(pair -> (byte[]) pair[0], ContainerCapture::compareUnsigned));
        for (int index = 1; index < encoded.size(); index++) {
            if (Arrays.equals((byte[]) encoded.get(index - 1)[0], (byte[]) encoded.get(index)[0])) {
                throw unsupportedContainer(
                        owner, field,
                        "The set of field " + field.name()
                                + " contains two elements with the same canonical encoding",
                        null);
            }
        }
        Set<IRValue> sorted = new LinkedHashSet<>();
        for (Object[] pair : encoded) {
            sorted.add((IRValue) pair[1]);
        }
        return new IRValue.SetValue(sorted);
    }

    static IRValue.MapValue canonicalMap(
            List<IRValue[]> entries, ClassId owner, FieldDescriptor field) {
        List<Object[]> encoded = new ArrayList<>(entries.size());
        for (IRValue[] pair : entries) {
            encoded.add(new Object[] {
                encodeCanonical(pair[0], owner, field), encodeCanonical(pair[1], owner, field), pair[0], pair[1]
            });
        }
        encoded.sort((left, right) -> {
            int byKey = compareUnsigned((byte[]) left[0], (byte[]) right[0]);
            return byKey != 0 ? byKey : compareUnsigned((byte[]) left[1], (byte[]) right[1]);
        });
        for (int index = 1; index < encoded.size(); index++) {
            if (Arrays.equals((byte[]) encoded.get(index - 1)[0], (byte[]) encoded.get(index)[0])) {
                throw unsupportedContainer(
                        owner, field,
                        "The map of field " + field.name()
                                + " contains two keys with the same canonical encoding",
                        null);
            }
        }
        Map<IRValue, IRValue> sorted = new LinkedHashMap<>();
        for (Object[] pair : encoded) {
            sorted.put((IRValue) pair[2], (IRValue) pair[3]);
        }
        return new IRValue.MapValue(sorted);
    }

    static byte[] encodeCanonical(IRValue value, ClassId owner, FieldDescriptor field) {
        try {
            return SchemaValueCodec.encodeValue(value);
        } catch (SchemaValueCodecException exception) {
            throw unsupportedContainer(
                    owner, field,
                    "A container element of field " + field.name()
                            + " has no canonical encoding: " + exception.getMessage(),
                    exception);
        }
    }

    static int compareUnsigned(byte[] left, byte[] right) {
        int common = Math.min(left.length, right.length);
        for (int index = 0; index < common; index++) {
            int comparison = Byte.compareUnsigned(left[index], right[index]);
            if (comparison != 0) {
                return comparison;
            }
        }
        return Integer.compare(left.length, right.length);
    }

    static void requireArrayComponent(
            Class<?> component,
            SchemaType element,
            FieldDescriptor field,
            ClassId owner,
            SchemaRuntime.CaptureContext context) {
        boolean acceptable;
        if (element instanceof SchemaType.PrimitiveType primitive) {
            acceptable = component == primitiveClass(primitive);
        } else if (element instanceof SchemaType.BoxedType boxed) {
            acceptable = component == boxedClass(boxed);
        } else if (element == SchemaType.SimpleType.BYTE_ARRAY) {
            acceptable = component == byte[].class;
        } else if (element == SchemaType.SimpleType.ENUM) {
            acceptable = component.isEnum();
        } else if (element instanceof SchemaType.SimpleType simple) {
            IRValue.TemporalKind kind = SchemaTypeResolver.temporalKindOf(simple);
            Class<?> expected = kind != null ? LeafCapture.expectedTemporalClass(kind) : simpleClass(simple);
            acceptable = expected == null || component == expected;
        } else if (element instanceof SchemaType.ReferenceType reference) {
            ClassBinding binding = context.bindingOf(reference.targetClassId());
            acceptable = binding == null || binding.type().isAssignableFrom(component);
        } else if (element instanceof SchemaType.ArrayType) {
            acceptable = component.isArray();
        } else if (element instanceof SchemaType.ListType) {
            acceptable = List.class.isAssignableFrom(component);
        } else if (element instanceof SchemaType.SetType) {
            acceptable = Set.class.isAssignableFrom(component);
        } else if (element instanceof SchemaType.MapType) {
            acceptable = Map.class.isAssignableFrom(component);
        } else if (element instanceof SchemaType.OptionalType) {
            acceptable = Optional.class.isAssignableFrom(component);
        } else {
            acceptable = true;
        }
        if (!acceptable) {
            throw SchemaRuntime.accessFailed(
                    owner, field,
                    "the array component " + component.getTypeName()
                            + " does not match the declared element type " + element);
        }
    }

    static Class<?> primitiveClass(SchemaType.PrimitiveType primitive) {
        return switch (primitive) {
            case BOOLEAN -> boolean.class;
            case BYTE -> byte.class;
            case SHORT -> short.class;
            case INT -> int.class;
            case LONG -> long.class;
            case FLOAT -> float.class;
            case DOUBLE -> double.class;
            case CHAR -> char.class;
        };
    }

    static Class<?> boxedClass(SchemaType.BoxedType boxed) {
        return switch (boxed) {
            case BOOLEAN -> Boolean.class;
            case BYTE -> Byte.class;
            case SHORT -> Short.class;
            case INT -> Integer.class;
            case LONG -> Long.class;
            case FLOAT -> Float.class;
            case DOUBLE -> Double.class;
            case CHARACTER -> Character.class;
        };
    }

    static Class<?> simpleClass(SchemaType.SimpleType simple) {
        return switch (simple) {
            case STRING -> String.class;
            case BIG_DECIMAL -> BigDecimal.class;
            case BIG_INTEGER -> BigInteger.class;
            case UUID -> UUID.class;
            default -> null;
        };
    }


}
