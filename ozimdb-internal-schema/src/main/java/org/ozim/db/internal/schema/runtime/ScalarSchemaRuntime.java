package org.ozim.db.internal.schema.runtime;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InaccessibleObjectException;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.query.FieldAccessor;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaType;
import org.ozim.db.api.schema.Transient;

/**
 * The scalar registration, capture, and hydration rules of the Durable Core tracer.
 *
 * <p>Registration is explicit: only the selected fields are persisted, and each
 * POJO selection must name its exact backing field. A descriptor is resolved once
 * and retained; re-registering the identical declaration is an idempotent no-op,
 * while any structural drift under the same Class ID fails closed.</p>
 *
 * <p>Capture reads every persisted field through its registered accessor exactly
 * once. Hydration constructs a not-yet-populated POJO shell through its public
 * no-arg constructor, then writes the persisted fields. Records, references,
 * containers, adapters, renames, and migration paths belong to later tickets and
 * are rejected rather than guessed.</p>
 */
public final class ScalarSchemaRuntime {

    private static final String REGISTER = "register";
    private static final String CAPTURE = "persist";
    private static final String HYDRATE = "hydrate";

    private ScalarSchemaRuntime() {
    }

    /**
     * Resolves the durable descriptor of one scalar POJO declaration.
     *
     * <p>When an existing descriptor is supplied it must match the declaration
     * exactly; it is returned unchanged so re-registration persists nothing.
     * Otherwise a version-1 descriptor is built with explicit and allocated
     * Field IDs.</p>
     *
     * @param type the concrete Java class
     * @param classId the resolved durable Class ID
     * @param existing the retained descriptor of the same Class ID, or {@code null}
     * @param selections the persisted-field selections
     * @return the retained or newly built descriptor
     * @throws IllegalArgumentException when an argument is null
     * @throws SchemaException with {@code INVALID_SCHEMA_DEFINITION},
     *     {@code FINAL_POJO_FIELD_UNSUPPORTED}, or {@code SCHEMA_VERSION_CONFLICT}
     *     when the declaration is unsupported or drifts from a retained version
     */
    public static SchemaDescriptor resolve(
            Class<?> type, ClassId classId, SchemaDescriptor existing, List<FieldSelection> selections) {
        Objects.requireNonNull(type, "Schema Java type cannot be null");
        Objects.requireNonNull(classId, "Schema Class ID cannot be null");
        Objects.requireNonNull(selections, "Schema field selections cannot be null");
        requireSupportedModelClass(type, classId);

        Map<String, FieldSelection> byName = new LinkedHashMap<>();
        for (FieldSelection selection : selections) {
            requireSupportedSelection(type, classId, selection);
            if (byName.putIfAbsent(selection.field().getName(), selection) != null) {
                throw invalidDefinition(classId, null,
                        "The field " + selection.field().getName() + " is declared more than once");
            }
        }

        if (existing != null) {
            return requireExactReRegistration(type, classId, existing, selections);
        }

        List<FieldDescriptor> fields = new ArrayList<>(selections.size());
        Set<Long> used = new TreeSet<>();
        for (FieldSelection selection : selections) {
            if (selection.fieldId() != null && !used.add(selection.fieldId().value())) {
                throw invalidDefinition(classId, selection.fieldId(),
                        "The Field ID " + selection.fieldId() + " is declared more than once");
            }
        }
        long next = 1;
        for (FieldSelection selection : selections) {
            Field field = selection.field();
            FieldId fieldId = selection.fieldId();
            if (fieldId == null) {
                while (used.contains(next)) {
                    next++;
                }
                fieldId = FieldId.of(next);
                used.add(next);
            }
            SchemaType schemaType = schemaType(field.getType());
            fields.add(new FieldDescriptor(
                    fieldId, field.getName(), schemaType, null, 0, enumNames(field.getType())));
        }
        return new SchemaDescriptor(classId, 1, null, type.getName(), fields);
    }

    /**
     * Builds the live runtime binding of one resolved descriptor.
     *
     * @param type the concrete Java class
     * @param descriptor the retained descriptor
     * @param selections the persisted-field selections
     * @return the runtime binding in ascending Field ID order
     * @throws IllegalArgumentException when an argument is null
     * @throws SchemaException with {@code INVALID_SCHEMA_DEFINITION} when a
     *     selected field is missing from the descriptor
     */
    public static ClassBinding bind(Class<?> type, SchemaDescriptor descriptor, List<FieldSelection> selections) {
        Objects.requireNonNull(type, "Schema Java type cannot be null");
        Objects.requireNonNull(descriptor, "Schema descriptor cannot be null");
        Objects.requireNonNull(selections, "Schema field selections cannot be null");
        Map<String, FieldSelection> byName = new LinkedHashMap<>();
        for (FieldSelection selection : selections) {
            byName.put(selection.field().getName(), selection);
        }
        Map<FieldId, FieldBinding> bindings = new TreeMap<>();
        for (FieldDescriptor field : descriptor.fields()) {
            FieldSelection selection = byName.get(field.name());
            if (selection == null) {
                throw invalidDefinition(descriptor.classId(), field.fieldId(),
                        "The runtime binding is missing the declared field " + field.name());
            }
            bindings.put(field.fieldId(), new FieldBinding(field.fieldId(), selection.field(), selection.accessor()));
        }
        return new ClassBinding(type, bindings);
    }

    /**
     * Captures one scalar POJO as an immutable intermediate object.
     *
     * @param root the root instance
     * @param descriptor the retained descriptor
     * @param binding the live runtime binding
     * @return the captured object
     * @throws IllegalArgumentException when an argument is null
     * @throws SchemaException with {@code FIELD_ACCESS_FAILED} when an accessor
     *     throws or returns a value that does not match the declared type, or with
     *     {@code INVALID_SCHEMA_DEFINITION} when the runtime binding does not cover
     *     a declared field
     */
    public static IRObject capture(Object root, SchemaDescriptor descriptor, ClassBinding binding) {
        Objects.requireNonNull(root, "The root object cannot be null");
        Objects.requireNonNull(descriptor, "Schema descriptor cannot be null");
        Objects.requireNonNull(binding, "Class binding cannot be null");
        Map<FieldId, IRValue> values = new LinkedHashMap<>();
        for (FieldDescriptor field : descriptor.fields()) {
            FieldBinding fieldBinding = binding.fields().get(field.fieldId());
            if (fieldBinding == null) {
                throw invalidDefinition(descriptor.classId(), field.fieldId(),
                        "The runtime binding does not cover the declared field " + field.name());
            }
            Object value;
            try {
                value = apply(fieldBinding.accessor(), root);
            } catch (RuntimeException exception) {
                throw new SchemaException(
                        ErrorCode.FIELD_ACCESS_FAILED,
                        CAPTURE,
                        new SchemaException.Context(null, descriptor.classId(), field.fieldId()),
                        "The accessor of field " + field.name() + " failed: " + exception.getMessage(),
                        exception);
            }
            values.put(field.fieldId(), toIRValue(value, field, descriptor.classId()));
        }
        return new IRObject(descriptor.classId(), descriptor.schemaVersion(), values);
    }

    /**
     * Hydrates one immutable object into a fresh scalar POJO shell.
     *
     * @param object the intermediate object
     * @param descriptor the descriptor retained by the object record
     * @param binding the live runtime binding
     * @return the hydrated instance
     * @throws IllegalArgumentException when an argument is null
     * @throws SchemaException with {@code CONSTRUCTOR_REJECTED},
     *     {@code MODULE_NOT_OPEN}, {@code FIELD_ACCESS_FAILED}, or
     *     {@code INVALID_SCHEMA_DEFINITION} when the shell cannot be built,
     *     written, or mapped to a declared field
     */
    public static Object hydrate(IRObject object, SchemaDescriptor descriptor, ClassBinding binding) {
        Objects.requireNonNull(object, "The intermediate object cannot be null");
        Objects.requireNonNull(descriptor, "Schema descriptor cannot be null");
        Objects.requireNonNull(binding, "Class binding cannot be null");
        Object instance = instantiate(binding.type(), descriptor.classId());
        for (FieldDescriptor field : descriptor.fields()) {
            FieldBinding fieldBinding = binding.fields().get(field.fieldId());
            if (fieldBinding == null) {
                throw invalidDefinition(descriptor.classId(), field.fieldId(),
                        "The runtime binding does not cover the declared field " + field.name());
            }
            IRValue value = object.fields().get(field.fieldId());
            if (value == null) {
                throw new SchemaException(
                        ErrorCode.FIELD_ACCESS_FAILED,
                        HYDRATE,
                        new SchemaException.Context(null, descriptor.classId(), field.fieldId()),
                        "A decoded object is missing Field ID " + field.fieldId()
                                + " of Class ID " + descriptor.classId(),
                        null);
            }
            Object javaValue;
            try {
                javaValue = toJava(value, fieldBinding.field().getType());
            } catch (RuntimeException exception) {
                throw new SchemaException(
                        ErrorCode.FIELD_ACCESS_FAILED,
                        HYDRATE,
                        new SchemaException.Context(null, descriptor.classId(), field.fieldId()),
                        "The retained value of field " + field.name() + " cannot be hydrated: "
                                + exception.getMessage(),
                        exception);
            }
            write(instance, fieldBinding.field(), javaValue, descriptor.classId(), field.fieldId());
        }
        return instance;
    }

    /**
     * Maps one supported Java field type to its scalar {@code SchemaType}.
     *
     * @param javaType the declared Java type
     * @return the scalar schema type
     * @throws IllegalArgumentException when the type is null
     * @throws SchemaException with {@code INVALID_SCHEMA_DEFINITION} when the type
     *     is outside the scalar grammar
     */
    public static SchemaType schemaType(Class<?> javaType) {
        Objects.requireNonNull(javaType, "Java field type cannot be null");
        if (javaType == boolean.class) {
            return SchemaType.PrimitiveType.BOOLEAN;
        }
        if (javaType == Boolean.class) {
            return SchemaType.BoxedType.BOOLEAN;
        }
        if (javaType == byte.class) {
            return SchemaType.PrimitiveType.BYTE;
        }
        if (javaType == Byte.class) {
            return SchemaType.BoxedType.BYTE;
        }
        if (javaType == short.class) {
            return SchemaType.PrimitiveType.SHORT;
        }
        if (javaType == Short.class) {
            return SchemaType.BoxedType.SHORT;
        }
        if (javaType == int.class) {
            return SchemaType.PrimitiveType.INT;
        }
        if (javaType == Integer.class) {
            return SchemaType.BoxedType.INT;
        }
        if (javaType == long.class) {
            return SchemaType.PrimitiveType.LONG;
        }
        if (javaType == Long.class) {
            return SchemaType.BoxedType.LONG;
        }
        if (javaType == float.class) {
            return SchemaType.PrimitiveType.FLOAT;
        }
        if (javaType == Float.class) {
            return SchemaType.BoxedType.FLOAT;
        }
        if (javaType == double.class) {
            return SchemaType.PrimitiveType.DOUBLE;
        }
        if (javaType == Double.class) {
            return SchemaType.BoxedType.DOUBLE;
        }
        if (javaType == char.class) {
            return SchemaType.PrimitiveType.CHAR;
        }
        if (javaType == Character.class) {
            return SchemaType.BoxedType.CHARACTER;
        }
        if (javaType == String.class) {
            return SchemaType.SimpleType.STRING;
        }
        if (javaType == BigDecimal.class) {
            return SchemaType.SimpleType.BIG_DECIMAL;
        }
        if (javaType == BigInteger.class) {
            return SchemaType.SimpleType.BIG_INTEGER;
        }
        if (javaType == UUID.class) {
            return SchemaType.SimpleType.UUID;
        }
        if (javaType == byte[].class) {
            return SchemaType.SimpleType.BYTE_ARRAY;
        }
        if (javaType.isEnum()) {
            return SchemaType.SimpleType.ENUM;
        }
        throw invalidDefinition(null, null,
                "The Java type " + javaType.getTypeName()
                        + " is outside the scalar grammar of the tracer");
    }

    private static SchemaDescriptor requireExactReRegistration(
            Class<?> type, ClassId classId, SchemaDescriptor existing, List<FieldSelection> selections) {
        if (!Objects.equals(existing.javaBinaryName(), type.getName())) {
            throw drift(classId, "The Class ID is already bound to " + existing.javaBinaryName());
        }
        if (existing.fields().size() != selections.size()) {
            throw drift(classId, "The retained descriptor has " + existing.fields().size()
                    + " fields but the declaration selects " + selections.size());
        }
        Map<String, FieldDescriptor> byName = new LinkedHashMap<>();
        for (FieldDescriptor field : existing.fields()) {
            byName.put(field.name(), field);
        }
        for (FieldSelection selection : selections) {
            FieldDescriptor retained = byName.get(selection.field().getName());
            if (retained == null) {
                throw drift(classId, "The field " + selection.field().getName() + " is not retained");
            }
            SchemaType declared = schemaType(selection.field().getType());
            if (!retained.type().equals(declared)) {
                throw drift(classId, "The field " + selection.field().getName()
                        + " is retained as " + retained.type() + " but is declared as " + declared);
            }
            if (selection.fieldId() != null && !selection.fieldId().equals(retained.fieldId())) {
                throw drift(classId, "The field " + selection.field().getName()
                        + " is retained as Field ID " + retained.fieldId());
            }
        }
        return existing;
    }

    private static void requireSupportedModelClass(Class<?> type, ClassId classId) {
        if (type.isInterface() || Modifier.isAbstract(type.getModifiers())) {
            throw invalidDefinition(classId, null,
                    "The persisted type " + type.getTypeName() + " must be a concrete class");
        }
        if (type.isArray() || type.isPrimitive() || type.isEnum()) {
            throw invalidDefinition(classId, null,
                    "The persisted type " + type.getTypeName() + " must be an ordinary class");
        }
        if (type.isRecord()) {
            throw invalidDefinition(classId, null,
                    "Record hydration arrives with ticket 13; the scalar tracer supports no-arg POJOs");
        }
        if (type.getSuperclass() != Object.class) {
            throw invalidDefinition(classId, null,
                    "Inherited persisted fields arrive with ticket 12; "
                            + type.getTypeName() + " must extend Object directly");
        }
    }

    private static void requireSupportedSelection(Class<?> type, ClassId classId, FieldSelection selection) {
        Field field = selection.field();
        if (Modifier.isStatic(field.getModifiers())) {
            throw invalidDefinition(classId, selection.fieldId(),
                    "The static field " + field.getName() + " cannot be persisted");
        }
        if (field.isSynthetic()) {
            throw invalidDefinition(classId, selection.fieldId(),
                    "The synthetic field " + field.getName() + " cannot be persisted");
        }
        if (field.getDeclaringClass() != type) {
            throw invalidDefinition(classId, selection.fieldId(),
                    "The field " + field.getName() + " is not declared by " + type.getTypeName());
        }
        if (Modifier.isTransient(field.getModifiers()) || field.isAnnotationPresent(Transient.class)) {
            throw invalidDefinition(classId, selection.fieldId(),
                    "The field " + field.getName()
                            + " is transient; a transient member cannot be persisted");
        }
        if (Modifier.isFinal(field.getModifiers())) {
            throw new SchemaException(
                    ErrorCode.FINAL_POJO_FIELD_UNSUPPORTED,
                    REGISTER,
                    new SchemaException.Context(null, classId, selection.fieldId()),
                    "The persisted field " + field.getName() + " is final; hydration cannot write it",
                    null);
        }
        schemaType(field.getType());
    }

    private static List<String> enumNames(Class<?> javaType) {
        if (!javaType.isEnum()) {
            return List.of();
        }
        Object[] constants = javaType.getEnumConstants();
        List<String> names = new ArrayList<>(constants.length);
        for (Object constant : constants) {
            names.add(((Enum<?>) constant).name());
        }
        return names;
    }

    private static IRValue toIRValue(Object value, FieldDescriptor field, ClassId classId) {
        SchemaType type = field.type();
        if (value == null) {
            if (type instanceof SchemaType.PrimitiveType) {
                throw accessFailed(classId, field, "a primitive field cannot be null");
            }
            return IRValue.NullValue.INSTANCE;
        }
        if (type == SchemaType.PrimitiveType.BOOLEAN || type == SchemaType.BoxedType.BOOLEAN) {
            return new IRValue.BooleanValue(require(value, Boolean.class, field, classId));
        }
        if (type == SchemaType.PrimitiveType.BYTE || type == SchemaType.BoxedType.BYTE) {
            return new IRValue.IntegralValue(IRValue.IntegralWidth.BYTE, require(value, Byte.class, field, classId));
        }
        if (type == SchemaType.PrimitiveType.SHORT || type == SchemaType.BoxedType.SHORT) {
            return new IRValue.IntegralValue(IRValue.IntegralWidth.SHORT, require(value, Short.class, field, classId));
        }
        if (type == SchemaType.PrimitiveType.INT || type == SchemaType.BoxedType.INT) {
            return new IRValue.IntegralValue(IRValue.IntegralWidth.INT, require(value, Integer.class, field, classId));
        }
        if (type == SchemaType.PrimitiveType.LONG || type == SchemaType.BoxedType.LONG) {
            return new IRValue.IntegralValue(IRValue.IntegralWidth.LONG, require(value, Long.class, field, classId));
        }
        if (type == SchemaType.PrimitiveType.FLOAT || type == SchemaType.BoxedType.FLOAT) {
            return new IRValue.FloatingValue(
                    IRValue.FloatingWidth.FLOAT, require(value, Float.class, field, classId).doubleValue());
        }
        if (type == SchemaType.PrimitiveType.DOUBLE || type == SchemaType.BoxedType.DOUBLE) {
            return new IRValue.FloatingValue(
                    IRValue.FloatingWidth.DOUBLE, require(value, Double.class, field, classId));
        }
        if (type == SchemaType.PrimitiveType.CHAR || type == SchemaType.BoxedType.CHARACTER) {
            return new IRValue.IntegralValue(
                    IRValue.IntegralWidth.CHAR, require(value, Character.class, field, classId));
        }
        if (type == SchemaType.SimpleType.STRING) {
            return new IRValue.StringValue(require(value, String.class, field, classId));
        }
        if (type == SchemaType.SimpleType.BIG_DECIMAL) {
            return new IRValue.DecimalValue(
                    IRValue.DecimalKind.BIG_DECIMAL, require(value, BigDecimal.class, field, classId));
        }
        if (type == SchemaType.SimpleType.BIG_INTEGER) {
            return new IRValue.DecimalValue(
                    IRValue.DecimalKind.BIG_INTEGER, require(value, BigInteger.class, field, classId));
        }
        if (type == SchemaType.SimpleType.UUID) {
            return new IRValue.UuidValue(require(value, UUID.class, field, classId));
        }
        if (type == SchemaType.SimpleType.BYTE_ARRAY) {
            return new IRValue.BytesValue(require(value, byte[].class, field, classId));
        }
        if (type == SchemaType.SimpleType.ENUM) {
            if (!(value instanceof Enum<?> enumValue)) {
                throw accessFailed(classId, field, "the value is not an enum constant");
            }
            return new IRValue.EnumValue(enumValue.name());
        }
        throw accessFailed(classId, field, "the declared type " + type + " is outside the scalar grammar");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object apply(FieldAccessor<?, ?> accessor, Object root) {
        return ((FieldAccessor) accessor).apply(root);
    }

    private static <T> T require(
            Object value, Class<T> expected, FieldDescriptor field, ClassId classId) {
        if (!expected.isInstance(value)) {
            throw accessFailed(classId, field, "the value is a " + value.getClass().getTypeName()
                    + " but the descriptor declares " + field.type());
        }
        return expected.cast(value);
    }

    private static Object toJava(IRValue value, Class<?> declaredType) {
        if (value instanceof IRValue.NullValue) {
            if (declaredType.isPrimitive()) {
                throw new IllegalArgumentException(
                        "A primitive field " + declaredType.getTypeName() + " cannot receive a null value");
            }
            return null;
        }
        if (value instanceof IRValue.BooleanValue booleanValue) {
            return booleanValue.value();
        }
        if (value instanceof IRValue.IntegralValue integral) {
            if (declaredType == byte.class || declaredType == Byte.class) {
                return (byte) integral.value();
            }
            if (declaredType == short.class || declaredType == Short.class) {
                return (short) integral.value();
            }
            if (declaredType == int.class || declaredType == Integer.class) {
                return (int) integral.value();
            }
            if (declaredType == long.class || declaredType == Long.class) {
                return integral.value();
            }
            if (declaredType == char.class || declaredType == Character.class) {
                return (char) integral.value();
            }
            throw new IllegalArgumentException("No integral width matches " + declaredType.getTypeName());
        }
        if (value instanceof IRValue.FloatingValue floating) {
            if (declaredType == float.class || declaredType == Float.class) {
                return (float) floating.value();
            }
            if (declaredType == double.class || declaredType == Double.class) {
                return floating.value();
            }
            throw new IllegalArgumentException("No floating width matches " + declaredType.getTypeName());
        }
        if (value instanceof IRValue.DecimalValue decimal) {
            if (declaredType == BigDecimal.class) {
                return decimal.value();
            }
            if (declaredType == BigInteger.class) {
                return decimal.value();
            }
            throw new IllegalArgumentException("No decimal kind matches " + declaredType.getTypeName());
        }
        if (value instanceof IRValue.StringValue string) {
            return string.value();
        }
        if (value instanceof IRValue.EnumValue enumValue) {
            return enumConstant(declaredType, enumValue.value());
        }
        if (value instanceof IRValue.UuidValue uuid) {
            return uuid.value();
        }
        if (value instanceof IRValue.BytesValue bytes) {
            return bytes.value();
        }
        throw new IllegalArgumentException("The value " + value.getClass().getSimpleName() + " is not a scalar");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object enumConstant(Class<?> declaredType, String name) {
        if (!declaredType.isEnum()) {
            throw new IllegalArgumentException(declaredType.getTypeName() + " is not an enum");
        }
        return Enum.valueOf((Class<? extends Enum>) declaredType.asSubclass(Enum.class), name);
    }

    private static Object instantiate(Class<?> type, ClassId classId) {
        Constructor<?> constructor;
        try {
            constructor = type.getDeclaredConstructor();
        } catch (NoSuchMethodException exception) {
            throw new SchemaException(
                    ErrorCode.CONSTRUCTOR_REJECTED,
                    HYDRATE,
                    new SchemaException.Context(null, classId, null),
                    "The POJO " + type.getTypeName() + " has no no-arg constructor",
                    exception);
        }
        try {
            constructor.setAccessible(true);
            return constructor.newInstance();
        } catch (InaccessibleObjectException exception) {
            throw notOpen(type, classId, exception);
        } catch (ReflectiveOperationException exception) {
            throw new SchemaException(
                    ErrorCode.CONSTRUCTOR_REJECTED,
                    HYDRATE,
                    new SchemaException.Context(null, classId, null),
                    "The no-arg constructor of " + type.getTypeName() + " rejected the shell construction",
                    exception);
        }
    }

    private static void write(
            Object instance, Field field, Object value, ClassId classId, FieldId fieldId) {
        try {
            field.setAccessible(true);
            field.set(instance, value);
        } catch (InaccessibleObjectException exception) {
            throw notOpen(field.getDeclaringClass(), classId, exception);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            throw new SchemaException(
                    ErrorCode.FIELD_ACCESS_FAILED,
                    HYDRATE,
                    new SchemaException.Context(null, classId, fieldId),
                    "The persisted field " + field.getName() + " could not be written: " + exception.getMessage(),
                    exception);
        }
    }

    private static SchemaException notOpen(Class<?> type, ClassId classId, Throwable cause) {
        String packageName = type.getPackageName();
        return new SchemaException(
                ErrorCode.MODULE_NOT_OPEN,
                HYDRATE,
                new SchemaException.Context(null, classId, null),
                "The package " + packageName + " of " + type.getTypeName() + " is not open to ozimdb.api. "
                        + "Declare opens " + packageName + " to ozimdb.api in that module.",
                cause);
    }

    private static SchemaException invalidDefinition(
            ClassId classId, FieldId fieldId, String message) {
        return new SchemaException(
                ErrorCode.INVALID_SCHEMA_DEFINITION,
                REGISTER,
                new SchemaException.Context(null, classId, fieldId),
                message,
                null);
    }

    private static SchemaException drift(ClassId classId, String message) {
        return new SchemaException(
                ErrorCode.SCHEMA_VERSION_CONFLICT,
                REGISTER,
                new SchemaException.Context(null, classId, null),
                message + "; a changed declaration requires an explicit schema version",
                null);
    }

    private static SchemaException accessFailed(
            ClassId classId, FieldDescriptor field, String message) {
        return new SchemaException(
                ErrorCode.FIELD_ACCESS_FAILED,
                CAPTURE,
                new SchemaException.Context(null, classId, field.fieldId()),
                "The accessor of field " + field.name() + " returned an incompatible value: " + message,
                null);
    }
}
