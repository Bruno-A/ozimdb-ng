package org.ozim.db.api.internal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.ozim.db.api.query.FieldAccessor;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.SchemaBindings;

/**
 * Reads the explicit offline schema bindings of {@link SchemaBindings} for the
 * engine, which materialization needs without any public accessor on the
 * value.
 *
 * <p>Schema bindings keep their accepted surface (constructors and accessors
 * non-public); the engine reaches those members through this bridge, which
 * lives in the same module as the values it reads. This type is not
 * compatibility API. It is qualified-exported only to
 * {@code ozimdb.internal.engine}.</p>
 */
public final class SchemaBindingAccess {

    private SchemaBindingAccess() {
    }

    /**
     * One explicit offline binding: an exact Java type bound to a durable
     * Class ID at a pinned target schema version, with accessors by Field ID.
     *
     * @param type the exact bound Java type
     * @param classId the durable class identity
     * @param targetVersion the pinned target schema version
     * @param fields the accessor mappings by stable Field ID
     */
    public record Input(
            Class<?> type,
            ClassId classId,
            int targetVersion,
            Map<FieldId, FieldAccessor<?, ?>> fields) {

        public Input {
            if (type == null || classId == null || fields == null) {
                throw new IllegalArgumentException("Binding type, class ID, and fields cannot be null");
            }
            if (targetVersion <= 0) {
                throw new IllegalArgumentException("Binding target schema version must be positive");
            }
            fields = Collections.unmodifiableMap(new LinkedHashMap<>(fields));
        }
    }

    /**
     * Returns every explicit binding supplied in one {@link SchemaBindings}.
     *
     * @param bindings the offline bindings to read
     * @return the binding inputs in supply order
     * @throws IllegalArgumentException when {@code bindings} is null
     */
    public static List<Input> inputs(SchemaBindings bindings) {
        if (bindings == null) {
            throw new IllegalArgumentException("Schema bindings cannot be null");
        }
        Map<?, ?> byType = (Map<?, ?>) ApiInternals.call(SchemaBindings.class, bindings, "bindings", Map.class);
        List<Input> inputs = new ArrayList<>();
        for (Map.Entry<?, ?> entry : byType.entrySet()) {
            Class<?> type = (Class<?>) entry.getKey();
            Object binding = entry.getValue();
            Class<?> bindingType = binding.getClass();
            ClassId classId = (ClassId) ApiInternals.call(bindingType, binding, "classId", ClassId.class);
            int targetVersion = (Integer) ApiInternals.call(bindingType, binding, "targetVersion", int.class);
            @SuppressWarnings("unchecked")
            Map<FieldId, FieldAccessor<?, ?>> fields =
                    (Map<FieldId, FieldAccessor<?, ?>>)
                            ApiInternals.call(bindingType, binding, "fields", Map.class);
            inputs.add(new Input(type, classId, targetVersion, fields));
        }
        return Collections.unmodifiableList(inputs);
    }
}
