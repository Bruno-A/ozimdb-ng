package org.ozim.db.api.internal;

import java.lang.reflect.Field;
import java.util.List;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.query.FieldAccessor;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.MigrationPath;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.api.schema.Upcaster;

/**
 * The implementation behind {@code ApiInternals}' schema-definition accessors:
 * per-element access to the selections, renames, adapters, and migration
 * paths a {@link SchemaDefinition} declares.
 *
 * <p>Schema definitions keep their accepted surface (constructors and
 * accessors non-public); the engine reaches those members through
 * {@code ApiInternals}, which delegates here. This type is package-private
 * implementation detail of the bridge, split out only to keep
 * {@code ApiInternals} under the source-size ceiling.</p>
 */
final class SchemaDefinitionAccess {

    private SchemaDefinitionAccess() {
    }

    /**
     * Returns the Java type of one schema definition.
     *
     * @param definition the definition
     * @return the declared Java type
     */
    static Class<?> schemaDefinitionType(SchemaDefinition definition) {
        return (Class<?>) ApiInternals.call(SchemaDefinition.class, definition, "type", Class.class);
    }

    /**
     * Returns the explicitly requested Class ID of one schema definition.
     *
     * @param definition the definition
     * @return the requested Class ID, or {@code null}
     */
    static ClassId schemaDefinitionClassId(SchemaDefinition definition) {
        return (ClassId) ApiInternals.call(SchemaDefinition.class, definition, "classId", ClassId.class);
    }

    /**
     * Returns the persisted-field selection count of one schema definition.
     *
     * @param definition the definition
     * @return the selection count
     */
    static int schemaDefinitionFieldCount(SchemaDefinition definition) {
        return schemaDefinitionElements(definition, "fields").size();
    }

    /**
     * Returns the requested Field ID of one persisted-field selection.
     *
     * @param definition the definition
     * @param index the selection index
     * @return the requested Field ID, or {@code null}
     */
    static FieldId schemaDefinitionFieldId(SchemaDefinition definition, int index) {
        Object selection = schemaDefinitionElements(definition, "fields").get(index);
        return (FieldId) ApiInternals.call(selection.getClass(), selection, "fieldId", FieldId.class);
    }

    /**
     * Returns the backing field of one persisted-field selection.
     *
     * @param definition the definition
     * @param index the selection index
     * @return the backing field, or {@code null} for an accessor-only selection
     */
    static Field schemaDefinitionField(SchemaDefinition definition, int index) {
        Object selection = schemaDefinitionElements(definition, "fields").get(index);
        return (Field) ApiInternals.call(selection.getClass(), selection, "field", Field.class);
    }

    /**
     * Returns the accessor of one persisted-field selection.
     *
     * @param definition the definition
     * @param index the selection index
     * @return the field accessor
     */
    static FieldAccessor<?, ?> schemaDefinitionAccessor(SchemaDefinition definition, int index) {
        Object selection = schemaDefinitionElements(definition, "fields").get(index);
        return (FieldAccessor<?, ?>) ApiInternals.call(selection.getClass(), selection, "accessor", FieldAccessor.class);
    }

    /**
     * Returns the explicit-omission selection count of one schema definition.
     *
     * @param definition the definition
     * @return the transient selection count
     */
    static int schemaDefinitionTransientCount(SchemaDefinition definition) {
        return schemaDefinitionElements(definition, "transientFields").size();
    }

    /**
     * Returns the backing field of one explicit-omission selection.
     *
     * @param definition the definition
     * @param index the selection index
     * @return the backing field, or {@code null} for an accessor-only selection
     */
    static Field schemaDefinitionTransientField(SchemaDefinition definition, int index) {
        Object selection = schemaDefinitionElements(definition, "transientFields").get(index);
        return (Field) ApiInternals.call(selection.getClass(), selection, "field", Field.class);
    }

    /**
     * Returns the accessor of one explicit-omission selection.
     *
     * @param definition the definition
     * @param index the selection index
     * @return the omission accessor
     */
    static FieldAccessor<?, ?> schemaDefinitionTransientAccessor(SchemaDefinition definition, int index) {
        Object selection = schemaDefinitionElements(definition, "transientFields").get(index);
        return (FieldAccessor<?, ?>) ApiInternals.call(selection.getClass(), selection, "accessor", FieldAccessor.class);
    }

    /**
     * Returns the adapter selection count of one schema definition.
     *
     * @param definition the definition
     * @return the adapter selection count
     */
    static int schemaDefinitionAdapterCount(SchemaDefinition definition) {
        return schemaDefinitionElements(definition, "adapters").size();
    }

    /**
     * Returns the accessor of one adapter selection.
     *
     * @param definition the definition
     * @param index the selection index
     * @return the field accessor the adapter is declared for
     */
    static FieldAccessor<?, ?> schemaDefinitionAdapterAccessor(
            SchemaDefinition definition, int index) {
        Object selection = schemaDefinitionElements(definition, "adapters").get(index);
        return (FieldAccessor<?, ?>) ApiInternals.call(
                selection.getClass(), selection, "accessor", FieldAccessor.class);
    }

    /**
     * Returns the adapter of one adapter selection.
     *
     * @param definition the definition
     * @param index the selection index
     * @return the declared type adapter
     */
    static TypeAdapter<?> schemaDefinitionAdapter(
            SchemaDefinition definition, int index) {
        Object selection = schemaDefinitionElements(definition, "adapters").get(index);
        return (TypeAdapter<?>) ApiInternals.call(
                selection.getClass(), selection, "adapter", TypeAdapter.class);
    }

    /**
     * Returns the rename selection count of one schema definition.
     *
     * @param definition the definition
     * @return the rename selection count
     */
    static int schemaDefinitionRenameCount(SchemaDefinition definition) {
        return schemaDefinitionElements(definition, "renames").size();
    }

    /**
     * Returns the migration-path count of one schema definition.
     *
     * @param definition the definition
     * @return the migration-path count
     */
    static int schemaDefinitionMigrationCount(SchemaDefinition definition) {
        return schemaDefinitionElements(definition, "migrations").size();
    }

    /**
     * Returns the stable Field ID of one rename selection.
     *
     * @param definition the definition
     * @param index the selection index
     * @return the retained Field ID the selection renames
     */
    static FieldId schemaDefinitionRenameFieldId(SchemaDefinition definition, int index) {
        Object selection = schemaDefinitionElements(definition, "renames").get(index);
        return (FieldId) ApiInternals.call(selection.getClass(), selection, "fieldId", FieldId.class);
    }

    /**
     * Returns the backing field of one rename selection, or {@code null} for an
     * accessor-only record rename.
     *
     * @param definition the definition
     * @param index the selection index
     * @return the backing field, or {@code null}
     */
    static Field schemaDefinitionRenameField(SchemaDefinition definition, int index) {
        Object selection = schemaDefinitionElements(definition, "renames").get(index);
        return (Field) ApiInternals.call(selection.getClass(), selection, "field", Field.class);
    }

    /**
     * Returns the accessor of one rename selection.
     *
     * @param definition the definition
     * @param index the selection index
     * @return the rename accessor
     */
    static FieldAccessor<?, ?> schemaDefinitionRenameAccessor(SchemaDefinition definition, int index) {
        Object selection = schemaDefinitionElements(definition, "renames").get(index);
        return (FieldAccessor<?, ?>) ApiInternals.call(selection.getClass(), selection, "accessor", FieldAccessor.class);
    }

    /**
     * Returns one migration path declaration of a definition.
     *
     * @param definition the definition
     * @param index the declaration index
     * @return the migration path
     */
    static MigrationPath schemaDefinitionMigration(SchemaDefinition definition, int index) {
        return (MigrationPath) schemaDefinitionElements(definition, "migrations").get(index);
    }

    /**
     * Returns the Class ID a migration path is declared for.
     *
     * @param path the migration path
     * @return the path Class ID
     */
    static ClassId migrationClassId(MigrationPath path) {
        return (ClassId) ApiInternals.call(path.getClass(), path, "classId", ClassId.class);
    }

    /**
     * Returns the source schema version of a migration path.
     *
     * @param path the migration path
     * @return the source version
     */
    static int migrationFromVersion(MigrationPath path) {
        return (Integer) ApiInternals.call(path.getClass(), path, "fromVersion", int.class);
    }

    /**
     * Returns the target schema version of a migration path.
     *
     * @param path the migration path
     * @return the target version
     */
    static int migrationToVersion(MigrationPath path) {
        return (Integer) ApiInternals.call(path.getClass(), path, "toVersion", int.class);
    }

    /**
     * Returns the ordered upcaster steps of a migration path.
     *
     * @param path the migration path
     * @return the steps in declaration order
     */
    @SuppressWarnings("unchecked")
    static List<Upcaster> migrationSteps(MigrationPath path) {
        return (List<Upcaster>) ApiInternals.call(path.getClass(), path, "steps", List.class);
    }

    private static List<?> schemaDefinitionElements(SchemaDefinition definition, String member) {
        return (List<?>) ApiInternals.call(SchemaDefinition.class, definition, member, List.class);
    }
}
