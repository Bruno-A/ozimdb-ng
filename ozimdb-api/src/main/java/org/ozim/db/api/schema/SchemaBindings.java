package org.ozim.db.api.schema;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.ozim.db.api.query.FieldAccessor;

/**
 * Immutable runtime-only input for offline schema hydration.
 *
 * <p>Each class binding pins a target schema version and its current accessors
 * by stable Field ID. Foundation validates builder shape only; completeness and
 * compatibility against a selected Historical State are checked during
 * materialization.</p>
 */
public final class SchemaBindings {
    private final Map<Class<?>, ClassBinding> bindings;

    private SchemaBindings(Builder builder) {
        Map<Class<?>, ClassBinding> copy = new LinkedHashMap<>();
        builder.bindings.forEach((type, binding) -> copy.put(type, binding.copy()));
        bindings = Collections.unmodifiableMap(copy);
    }

    public static Builder builder() {
        return new Builder();
    }

    Map<Class<?>, ClassBinding> bindings() {
        return bindings;
    }

    static final class ClassBinding {
        private final ClassId classId;
        private final int targetVersion;
        private final Map<FieldId, FieldAccessor<?, ?>> fields;

        private ClassBinding(ClassId classId, int targetVersion, Map<FieldId, FieldAccessor<?, ?>> fields) {
            this.classId = classId;
            this.targetVersion = targetVersion;
            this.fields = Collections.unmodifiableMap(new LinkedHashMap<>(fields));
        }

        private ClassBinding(ClassBinding source) {
            classId = source.classId;
            targetVersion = source.targetVersion;
            fields = source.fields;
        }

        private ClassBinding withField(FieldId fieldId, FieldAccessor<?, ?> accessor) {
            Map<FieldId, FieldAccessor<?, ?>> copy = new LinkedHashMap<>(fields);
            copy.put(fieldId, accessor);
            return new ClassBinding(classId, targetVersion, copy);
        }

        private ClassBinding copy() {
            return new ClassBinding(this);
        }

        ClassId classId() {
            return classId;
        }

        int targetVersion() {
            return targetVersion;
        }

        Map<FieldId, FieldAccessor<?, ?>> fields() {
            return fields;
        }
    }

    public static final class Builder {
        private final Map<Class<?>, ClassBinding> bindings;
        private Class<?> currentType;

        private Builder() {
            bindings = new LinkedHashMap<>();
        }

        private Builder(Builder source) {
            bindings = new LinkedHashMap<>(source.bindings);
            currentType = source.currentType;
        }

        public Builder bind(Class<?> type, ClassId classId, int targetVersion) {
            if (type == null || classId == null) {
                throw new IllegalArgumentException("Binding Java type and Class ID cannot be null");
            }
            if (targetVersion <= 0) {
                throw new IllegalArgumentException("Binding target schema version must be positive");
            }
            Builder copy = new Builder(this);
            copy.bindings.put(type, new ClassBinding(classId, targetVersion, Map.of()));
            copy.currentType = type;
            return copy;
        }

        public Builder field(FieldId fieldId, FieldAccessor<?, ?> accessor) {
            if (currentType == null) {
                throw new IllegalArgumentException("field(...) requires a preceding bind(...) call");
            }
            if (fieldId == null || accessor == null) {
                throw new IllegalArgumentException("Binding Field ID and accessor cannot be null");
            }
            ClassBinding current = bindings.get(currentType);
            if (current.fields().containsKey(fieldId)) {
                throw new IllegalArgumentException("A Field ID can be mapped only once per class binding");
            }
            Builder copy = new Builder(this);
            copy.bindings.put(currentType, current.withField(fieldId, accessor));
            return copy;
        }

        public SchemaBindings build() {
            return new SchemaBindings(this);
        }
    }
}
