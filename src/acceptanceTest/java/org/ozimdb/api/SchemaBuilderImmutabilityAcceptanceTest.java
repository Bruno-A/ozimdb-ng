package org.ozimdb.api;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.query.FieldAccessor;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.MigrationPath;
import org.ozim.db.api.schema.SchemaBindings;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.api.schema.Upcaster;
import org.ozim.db.api.schema.UpcasterId;

class SchemaBuilderImmutabilityAcceptanceTest {

    @Test
    void schemaDefinitionBranchesWithoutMutatingEarlierBuilders() throws ReflectiveOperationException {
        FieldAccessor<Model, String> name = Model::name;
        Field field = Model.class.getDeclaredField("name");
        TypeAdapter<Model> adapter = new ModelAdapter();
        MigrationPath path = MigrationPath.builder(ClassId.of(1), 1, 2)
                .step(new ModelUpcaster())
                .build();

        SchemaDefinition.Builder<Model> original = SchemaDefinition.builder(Model.class);
        SchemaDefinition.Builder<Model> identified = original.classId(ClassId.of(1));
        assertNotSame(original, identified);
        SchemaDefinition.Builder<Model> selected = identified
                .field(name)
                .field(FieldId.of(2), name)
                .field(field, name)
                .field(FieldId.of(3), field, name);
        assertNotSame(identified, selected);
        SchemaDefinition.Builder<Model> configured = selected
                .transientField(name)
                .transientField(field, name)
                .adapter(name, adapter)
                .rename(FieldId.of(3), name)
                .rename(FieldId.of(3), field, name)
                .migration(path);
        assertNotSame(selected, configured);

        assertBuilds(original);
        assertBuilds(identified);
        assertBuilds(selected);
        assertBuilds(configured);
        assertThrows(IllegalArgumentException.class, () -> configured.migration(null));
        assertBuilds(configured);
    }

    @Test
    void schemaDefinitionRejectsNullBuilderArgumentsWithoutReflectionProbes() {
        SchemaDefinition.Builder<Model> builder = SchemaDefinition.builder(Model.class);
        assertThrows(IllegalArgumentException.class, () -> SchemaDefinition.builder(null));
        assertThrows(IllegalArgumentException.class, () -> builder.classId(null));
        assertThrows(IllegalArgumentException.class, () -> builder.field((FieldAccessor<Model, ?>) null));
        assertThrows(IllegalArgumentException.class, () -> builder.field((Field) null, Model::name));
        assertThrows(IllegalArgumentException.class, () -> builder.field((FieldId) null, Model::name));
        assertThrows(IllegalArgumentException.class,
                () -> builder.field(null, null, Model::name));
        assertThrows(IllegalArgumentException.class, () -> builder.transientField((FieldAccessor<Model, ?>) null));
        assertThrows(IllegalArgumentException.class, () -> builder.transientField((Field) null, Model::name));
        assertThrows(IllegalArgumentException.class, () -> builder.adapter(null, new ModelAdapter()));
        assertThrows(IllegalArgumentException.class, () -> builder.adapter(Model::name, null));
        assertThrows(IllegalArgumentException.class, () -> builder.rename(null, Model::name));
        assertThrows(IllegalArgumentException.class, () -> builder.rename(FieldId.of(1), (Field) null, Model::name));
        assertThrows(IllegalArgumentException.class, () -> builder.migration(null));
        assertBuilds(builder);
    }

    @Test
    void migrationPathBuilderSnapshotsStepsAndDefersExecutableValidation() {
        ClassId classId = ClassId.of(8);
        MigrationPath.Builder original = MigrationPath.builder(classId, 1, 3);
        MigrationPath.Builder withStep = original.step(new ModelUpcaster());
        assertNotSame(original, withStep);
        assertBuilds(original);
        assertBuilds(withStep);
        assertThrows(IllegalArgumentException.class, () -> original.step(null));
        assertBuilds(original);

        assertThrows(IllegalArgumentException.class, () -> MigrationPath.builder(null, 1, 2));
        assertThrows(IllegalArgumentException.class, () -> MigrationPath.builder(classId, 0, 2));
        assertThrows(IllegalArgumentException.class, () -> MigrationPath.builder(classId, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> MigrationPath.builder(classId, 2, 2));
        assertThrows(IllegalArgumentException.class, () -> MigrationPath.builder(classId, 3, 2));
    }

    @Test
    void schemaBindingsBuilderSnapshotsBranchesAndScopesFieldsToTheLatestBinding() {
        FieldAccessor<Model, String> name = Model::name;
        SchemaBindings.Builder original = SchemaBindings.builder();
        SchemaBindings.Builder bound = original.bind(Model.class, ClassId.of(1), 2);
        assertNotSame(original, bound);
        SchemaBindings.Builder mapped = bound.field(FieldId.of(1), name);
        assertNotSame(bound, mapped);
        SchemaBindings.Builder secondClass = mapped.bind(OtherModel.class, ClassId.of(2), 1);
        assertNotSame(mapped, secondClass);

        assertBuilds(original);
        assertBuilds(bound);
        assertBuilds(mapped);
        assertBuilds(secondClass);
        assertThrows(IllegalArgumentException.class, () -> mapped.field(FieldId.of(1), name));
        assertBuilds(mapped);
    }

    @Test
    void schemaBindingsRejectsInvalidPureBuilderState() {
        FieldAccessor<Model, String> name = Model::name;
        SchemaBindings.Builder builder = SchemaBindings.builder();
        assertThrows(IllegalArgumentException.class, () -> builder.field(FieldId.of(1), name));
        assertThrows(IllegalArgumentException.class, () -> builder.bind(null, ClassId.of(1), 1));
        assertThrows(IllegalArgumentException.class, () -> builder.bind(Model.class, null, 1));
        assertThrows(IllegalArgumentException.class, () -> builder.bind(Model.class, ClassId.of(1), 0));
        assertThrows(IllegalArgumentException.class, () -> builder.bind(Model.class, ClassId.of(1), -1));

        SchemaBindings.Builder bound = builder.bind(Model.class, ClassId.of(1), 1);
        assertThrows(IllegalArgumentException.class, () -> bound.field(null, name));
        assertThrows(IllegalArgumentException.class, () -> bound.field(FieldId.of(1), null));
        assertBuilds(bound);
    }

    private static void assertBuilds(SchemaDefinition.Builder<?> builder) {
        assertDoesNotThrow(() -> {
            builder.build();
        });
    }

    private static void assertBuilds(MigrationPath.Builder builder) {
        assertDoesNotThrow(() -> {
            builder.build();
        });
    }

    private static void assertBuilds(SchemaBindings.Builder builder) {
        assertDoesNotThrow(() -> {
            builder.build();
        });
    }

    private record Model(String name) {}

    private record OtherModel(String value) {}

    private static final class ModelAdapter implements TypeAdapter<Model> {
        @Override
        public AdapterId id() {
            return AdapterId.of("builder-model");
        }

        @Override
        public int version() {
            return 1;
        }

        @Override
        public IRValue encode(Model value) {
            return new IRValue.StringValue(value.name());
        }

        @Override
        public Model decode(IRValue value) {
            return new Model(((IRValue.StringValue) value).value());
        }
    }

    private static final class ModelUpcaster implements Upcaster {
        @Override
        public UpcasterId id() {
            return UpcasterId.of("builder-upcaster");
        }

        @Override
        public ClassId classId() {
            return ClassId.of(1);
        }

        @Override
        public int fromVersion() {
            return 1;
        }

        @Override
        public int toVersion() {
            return 2;
        }

        @Override
        public IRObject upgrade(IRObject source) {
            return source;
        }
    }
}
