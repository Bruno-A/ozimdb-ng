package org.ozim.db.api.schema;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.query.FieldAccessor;

/**
 * Immutable declaration of one persisted Java class.
 *
 * <p>The Foundation builder snapshots explicit selections without inspecting
 * Java classes. Reflection, inheritance flattening, omission conflicts, adapter
 * compatibility, and registration identity are validated by the schema
 * registration milestone.</p>
 */
public final class SchemaDefinition {
    private final Class<?> type;
    private final ClassId classId;
    private final List<FieldSelection> fields;
    private final List<TransientSelection> transientFields;
    private final List<AdapterSelection> adapters;
    private final List<RenameSelection> renames;
    private final List<MigrationPath> migrations;

    private SchemaDefinition(Builder<?> builder) {
        type = builder.type;
        classId = builder.classId;
        fields = List.copyOf(builder.fields);
        transientFields = List.copyOf(builder.transientFields);
        adapters = List.copyOf(builder.adapters);
        renames = List.copyOf(builder.renames);
        migrations = List.copyOf(builder.migrations);
    }

    public static <T> Builder<T> builder(Class<T> type) {
        if (type == null) {
            throw new IllegalArgumentException("Schema Java type cannot be null");
        }
        return new Builder<>(type);
    }

    Class<?> type() {
        return type;
    }

    ClassId classId() {
        return classId;
    }

    List<FieldSelection> fields() {
        return fields;
    }

    List<TransientSelection> transientFields() {
        return transientFields;
    }

    List<AdapterSelection> adapters() {
        return adapters;
    }

    List<RenameSelection> renames() {
        return renames;
    }

    List<MigrationPath> migrations() {
        return migrations;
    }

    record FieldSelection(FieldId fieldId, Field field, FieldAccessor<?, ?> accessor) {
        FieldSelection {
            if (accessor == null) {
                throw new IllegalArgumentException("Persisted field accessor cannot be null");
            }
        }
    }

    record TransientSelection(Field field, FieldAccessor<?, ?> accessor) {
        TransientSelection {
            if (accessor == null) {
                throw new IllegalArgumentException("Transient field accessor cannot be null");
            }
        }
    }

    record AdapterSelection(FieldAccessor<?, ?> accessor, TypeAdapter<?> adapter) {
        AdapterSelection {
            if (accessor == null || adapter == null) {
                throw new IllegalArgumentException("Field accessor and adapter cannot be null");
            }
        }
    }

    record RenameSelection(FieldId fieldId, Field field, FieldAccessor<?, ?> accessor) {
        RenameSelection {
            if (fieldId == null || accessor == null) {
                throw new IllegalArgumentException("Rename Field ID and accessor cannot be null");
            }
        }
    }

    public static final class Builder<T> {
        private final Class<T> type;
        private final List<FieldSelection> fields;
        private final List<TransientSelection> transientFields;
        private final List<AdapterSelection> adapters;
        private final List<RenameSelection> renames;
        private final List<MigrationPath> migrations;
        private ClassId classId;

        private Builder(Class<T> type) {
            this.type = type;
            fields = new ArrayList<>();
            transientFields = new ArrayList<>();
            adapters = new ArrayList<>();
            renames = new ArrayList<>();
            migrations = new ArrayList<>();
        }

        private Builder(Builder<T> source) {
            type = source.type;
            classId = source.classId;
            fields = new ArrayList<>(source.fields);
            transientFields = new ArrayList<>(source.transientFields);
            adapters = new ArrayList<>(source.adapters);
            renames = new ArrayList<>(source.renames);
            migrations = new ArrayList<>(source.migrations);
        }

        public Builder<T> classId(ClassId classId) {
            if (classId == null) {
                throw new IllegalArgumentException("Schema Class ID cannot be null");
            }
            Builder<T> copy = new Builder<>(this);
            copy.classId = classId;
            return copy;
        }

        public Builder<T> field(FieldAccessor<T, ?> accessor) {
            Builder<T> copy = new Builder<>(this);
            copy.fields.add(new FieldSelection(null, null, accessor));
            return copy;
        }

        public Builder<T> field(Field field, FieldAccessor<T, ?> accessor) {
            if (field == null) {
                throw new IllegalArgumentException("Backing field cannot be null");
            }
            Builder<T> copy = new Builder<>(this);
            copy.fields.add(new FieldSelection(null, field, accessor));
            return copy;
        }

        public Builder<T> field(FieldId fieldId, FieldAccessor<T, ?> accessor) {
            if (fieldId == null) {
                throw new IllegalArgumentException("Field ID cannot be null");
            }
            Builder<T> copy = new Builder<>(this);
            copy.fields.add(new FieldSelection(fieldId, null, accessor));
            return copy;
        }

        public Builder<T> field(FieldId fieldId, Field field, FieldAccessor<T, ?> accessor) {
            if (fieldId == null || field == null) {
                throw new IllegalArgumentException("Field ID and backing field cannot be null");
            }
            Builder<T> copy = new Builder<>(this);
            copy.fields.add(new FieldSelection(fieldId, field, accessor));
            return copy;
        }

        public Builder<T> transientField(FieldAccessor<T, ?> accessor) {
            Builder<T> copy = new Builder<>(this);
            copy.transientFields.add(new TransientSelection(null, accessor));
            return copy;
        }

        public Builder<T> transientField(Field field, FieldAccessor<T, ?> accessor) {
            if (field == null) {
                throw new IllegalArgumentException("Backing field cannot be null");
            }
            Builder<T> copy = new Builder<>(this);
            copy.transientFields.add(new TransientSelection(field, accessor));
            return copy;
        }

        public Builder<T> adapter(FieldAccessor<T, ?> accessor, TypeAdapter<?> adapter) {
            Builder<T> copy = new Builder<>(this);
            copy.adapters.add(new AdapterSelection(accessor, adapter));
            return copy;
        }

        public Builder<T> rename(FieldId fieldId, FieldAccessor<T, ?> accessor) {
            Builder<T> copy = new Builder<>(this);
            copy.renames.add(new RenameSelection(fieldId, null, accessor));
            return copy;
        }

        public Builder<T> rename(FieldId fieldId, Field field, FieldAccessor<T, ?> accessor) {
            if (fieldId == null || field == null) {
                throw new IllegalArgumentException("Rename Field ID and backing field cannot be null");
            }
            Builder<T> copy = new Builder<>(this);
            copy.renames.add(new RenameSelection(fieldId, field, accessor));
            return copy;
        }

        /**
         * Returns a builder carrying one migration path declaration.
         *
         * <p>When the declaration evolves an already-registered Class ID, the
         * path must cover the current version to the new version with adjacent
         * executable steps whose Class ID, stable Upcaster IDs, and versions
         * match the durable steps published in the same registration. When the
         * declaration exactly re-registers the current shape, a supplied path
         * publishes nothing durable and instead binds its executables, provided
         * it matches a retained durable path exactly. A first registration
         * cannot supply migration paths.</p>
         *
         * @param path a non-null migration path for this definition's Class ID
         * @return a new immutable builder
         * @throws IllegalArgumentException if the path is null
         */
        public Builder<T> migration(MigrationPath path) {
            if (path == null) {
                throw new IllegalArgumentException("Migration path cannot be null");
            }
            Builder<T> copy = new Builder<>(this);
            copy.migrations.add(path);
            return copy;
        }

        public SchemaDefinition build() {
            return new SchemaDefinition(this);
        }
    }
}
