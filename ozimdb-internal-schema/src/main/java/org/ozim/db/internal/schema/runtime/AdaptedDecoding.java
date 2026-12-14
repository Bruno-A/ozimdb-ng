package org.ozim.db.internal.schema.runtime;

import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.IRValue;

/**
 * Decoding of adapted and enum leaf values during hydration.
 *
 * <p>Custom adapters decode only after their durable identity matches the
 * executable adapter exactly, and the decoded value must re-encode to the
 * stored IR value; an unresolved historical enum name fails
 * {@code MIGRATION_REQUIRED} instead of leaking a reflective failure.</p>
 */
final class AdaptedDecoding {

    private AdaptedDecoding() {
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static Object decode(
            IRValue value, FieldDescriptor field, FieldBinding fieldBinding, ClassId owner) {
        TypeAdapter adapter = fieldBinding.adapter();
        if (adapter == null) {
            throw adapterFailure(
                    ErrorCode.ADAPTER_UNAVAILABLE, owner, field,
                    "No executable adapter is registered for (" + field.adapterId().value()
                            + ", " + field.adapterVersion() + ")");
        }
        if (!adapter.id().equals(field.adapterId()) || adapter.version() != field.adapterVersion()) {
            throw adapterFailure(
                    ErrorCode.ADAPTER_VERSION_MISMATCH, owner, field,
                    "The supplied adapter (" + adapter.id().value() + ", " + adapter.version()
                            + ") has no exact version match for the durable identity ("
                            + field.adapterId().value() + ", " + field.adapterVersion() + ")");
        }
        Object decoded;
        try {
            decoded = adapter.decode(value);
        } catch (RuntimeException exception) {
            throw adapterFailure(
                    ErrorCode.ADAPTER_ROUNDTRIP_MISMATCH, owner, field,
                    "The adapter of field " + field.name() + " failed to decode its value: "
                            + exception.getMessage(), exception);
        }
        if (decoded == null) {
            throw adapterFailure(
                    ErrorCode.ADAPTER_ROUNDTRIP_MISMATCH, owner, field,
                    "The adapter of field " + field.name() + " decoded its value to null");
        }
        IRValue roundTrip;
        try {
            roundTrip = (IRValue) adapter.encode(decoded);
        } catch (RuntimeException exception) {
            throw adapterFailure(
                    ErrorCode.ADAPTER_ROUNDTRIP_MISMATCH, owner, field,
                    "The adapter of field " + field.name() + " failed to re-encode its decoded value: "
                            + exception.getMessage(), exception);
        }
        if (!value.equals(roundTrip)) {
            throw adapterFailure(
                    ErrorCode.ADAPTER_ROUNDTRIP_MISMATCH, owner, field,
                    "The adapter of field " + field.name() + " does not round-trip canonically: "
                            + "encode(decode(ir)) differs from the stored ir value");
        }
        return decoded;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static Object enumConstant(
            Class<?> declaredType, String name, ClassId owner, FieldDescriptor field) {
        if (!declaredType.isEnum()) {
            throw new IllegalArgumentException(declaredType.getTypeName() + " is not an enum");
        }
        try {
            return Enum.valueOf((Class<? extends Enum>) declaredType.asSubclass(Enum.class), name);
        } catch (IllegalArgumentException failure) {
            throw new SchemaException(
                    ErrorCode.MIGRATION_REQUIRED,
                    SchemaRuntime.HYDRATE,
                    new SchemaException.Context(null, owner, field.fieldId()),
                    "The stored enum value '" + name + "' of field " + field.name()
                            + " is not a constant of the current enum " + declaredType.getTypeName()
                            + "; the historical name is preserved in the stored object but "
                            + "requires a migration path to materialize",
                    failure);
        }
    }

    static SchemaException adapterFailure(
            ErrorCode code, ClassId owner, FieldDescriptor field, String message) {
        return adapterFailure(code, owner, field, message, null);
    }

    static SchemaException adapterFailure(
            ErrorCode code, ClassId owner, FieldDescriptor field, String message, Throwable cause) {
        return SchemaRuntime.adapterFailure(
                SchemaRuntime.HYDRATE, code, owner, field.fieldId(), message, cause);
    }
}
