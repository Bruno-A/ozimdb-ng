package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves compatible schema evolution of ticket 16 through the real engine.
 *
 * <p>Every case runs in a child JVM on a real module path: a database persisted
 * under one declaration is evolved by registering the next declaration under the
 * same stable identities, and lazy reads, snapshot pinning, renames, enum
 * changes, and the migration gate surface through the public contract.</p>
 */
class SchemaEvolutionAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void addedRemovedAndWidenedFieldsEvolveLazily() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("basic");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("101", result.property("basic.v1.classId"));
            assertEquals("2", result.property("basic.currentVersion"));
            assertEquals("name,age,legacy", result.property("basic.v1names"),
                    "The historical descriptor is retained unchanged");
            assertEquals("name,age,nickname", result.property("basic.v2names"));
            assertEquals("LONG", result.property("basic.v2agetype"));
            assertEquals("Ada", result.property("basic.name"));
            assertEquals("42", result.property("basic.age"), "int to long widening is transparent");
            assertEquals("null", result.property("basic.nickname"),
                    "An added field receives the Java default");
            assertEquals("Bob|7|null", result.property("basic.bob"),
                    "An untouched object stored at v1 still reads at the snapshot target");
            assertEquals("Ada", result.property("basic.reopened.name"));
            assertEquals("42", result.property("basic.reopened.age"));
            assertEquals("Countess", result.property("basic.reopened.nickname"),
                    "An evolved object is stored at the latest version on its next explicit write");
            assertEquals("2", result.property("basic.reopened.currentVersion"));
            assertEquals("name,age,legacy", result.property("basic.reopened.v1names"));
        });
    }

    @Test
    void snapshotsPinTheirSchemaVersion() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("snapshot");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("1", result.property("snapshot.old.version.before"));
            assertEquals("1", result.property("snapshot.old.version"),
                    "A snapshot keeps the schema version it began with");
            assertEquals("Ada|42|FORMER", result.property("snapshot.old.loaded"),
                    "The old snapshot still hydrates the pre-evolution shape");
            assertEquals("2", result.property("snapshot.new.version"));
            assertEquals("Ada|42|null", result.property("snapshot.new.loaded"),
                    "A new snapshot lazily evolves the untouched stored object");
        });
    }

    @Test
    void recordComponentsEvolveLazily() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("record");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("2", result.property("record.currentVersion"));
            assertEquals("label,count", result.property("record.v1names"));
            assertEquals("label,count,note", result.property("record.v2names"));
            assertEquals("apples|3|null", result.property("record.loaded"),
                    "An added record component receives the Java default and count widens");
            assertEquals("apples|3|fresh", result.property("record.reopened"),
                    "An explicit write stores the evolved record at the latest version");
        });
    }

    @Test
    void sameTransactionEvolutionPublishesOneNetVersion() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("netfinal");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("2", result.property("netfinal.version"),
                    "Two registrations in one transaction mint exactly one new version");
            assertEquals("name,age,nickname,city", result.property("netfinal.v2names"),
                    "The published descriptor is the final registered shape");
            assertEquals("EMPTY_TRANSACTION", result.property("netfinal.revert"),
                    "Registering away and back to the retained shape publishes nothing");
        });
    }

    @Test
    void fieldRenamesRebindWithoutNewVersion() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("fieldrename");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("1", result.property("fieldrename.version"),
                    "A pure field rename creates no schema version");
            assertEquals("name,age,legacy", result.property("fieldrename.names"),
                    "The historical descriptor keeps the original field name");
            assertEquals("Ada|42|FORMER", result.property("fieldrename.loaded"));
            assertEquals("Ada|42|FORMER", result.property("fieldrename.startup"),
                    "Startup re-registration rebinds the renamed field by explicit Field ID");
        });
    }

    @Test
    void classRenamesRebindTheDurableBindingOnly() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("classrename");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("1", result.property("classrename.version"),
                    "A pure class rename creates no schema version");
            assertEquals("org.ozimdb.test.schemaevolution.PersonV1",
                    result.property("classrename.descriptorName"),
                    "The historical descriptor keeps the original binary name");
            assertEquals("Ada|42|FORMER", result.property("classrename.loaded"));
            assertEquals("101", result.property("classrename.startup.classId"));
            assertEquals("Ada|42|FORMER", result.property("classrename.startup"),
                    "Startup binds the renamed class by its explicit Class ID");
            assertEquals("101", result.property("classrename.byname.classId"),
                    "Name recovery follows the durable binding, not the historical descriptor");
            assertEquals("Ada|42|FORMER", result.property("classrename.byname"));
        });
    }

    @Test
    void enumAppendicesEvolveAndRemovalsRequireMigration() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("enum");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("2", result.property("enum.version"));
            assertEquals("GREEN,RED", result.property("enum.v1names"),
                    "The historical enum vocabulary is retained by name");
            assertEquals("BLUE,GREEN,RED", result.property("enum.v2names"));
            assertEquals("GREEN", result.property("enum.loaded"),
                    "A stored enum value reads by name under the appended vocabulary");
            assertEquals("MIGRATION_REQUIRED", result.property("enum.renameError"));
            assertEquals("MIGRATION_REQUIRED", result.property("enum.removalError"));
            assertEquals("2", result.property("enum.versionAfter"),
                    "Rejected enum changes publish no new version");
            assertEquals("GREEN", result.property("enum.stillReadable"));
        });
    }

    @Test
    void unsafeChangesFailWithMigrationRequired() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("unsafe");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("MIGRATION_REQUIRED", result.property("unsafe.narrowing"));
            assertEquals("MIGRATION_REQUIRED", result.property("unsafe.collectionKind"));
            assertEquals("MIGRATION_REQUIRED", result.property("unsafe.referenceTarget"));
            assertEquals("MIGRATION_REQUIRED", result.property("unsafe.adapterVersion"));
            assertEquals("MIGRATION_REQUIRED", result.property("unsafe.hierarchy"));
            assertEquals("MIGRATION_REQUIRED", result.property("unsafe.identitySwap"),
                    "Crossed FieldIDs transpose stored values and are not renames");
            assertEquals("MIGRATION_REQUIRED", result.property("unsafe.hierarchyMove"),
                    "Moving a field between superclass and subclass requires migration "
                            + "even when the flattened child descriptor is unchanged");
            assertEquals("1", result.property("unsafe.baseVersion"),
                    "The failed batch publishes nothing, superclass evolution included");
            assertEquals("1", result.property("unsafe.pathVersion"));
            assertEquals("1", result.property("unsafe.collVersion"));
            assertEquals("1", result.property("unsafe.refVersion"));
            assertEquals("1", result.property("unsafe.moneyVersion"));
            assertEquals("1", result.property("unsafe.childVersion"));
        });
    }

    @Test
    void suppliedMigrationPathsPublishAndExecute() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("path");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("2", result.property("path.version"),
                    "A supplied covering path allows the registration to publish");
            assertEquals("5", result.property("path.freshValue"),
                    "Objects stored at the target version remain readable");
            assertEquals("9", result.property("path.migratedValue"),
                    "The supplying handle executes the bound upcaster on read");
            assertEquals("9", result.property("path.resuppliedValue"),
                    "Exact re-registration carrying the retained path rebinds its executables");
            assertEquals("UPCASTER_MISSING", result.property("path.reopenedError"),
                    "After reopen without re-supply the durable path has no bound executable");
            assertEquals("9", result.property("path.startupValue"),
                    "A startup definition carrying the retained path binds its executables at open");
            assertEquals("2", result.property("zero.version"),
                    "A zero-step path may accompany an automatic change");
            assertEquals("zero|null", result.property("zero.loaded"));
        });
    }

    private Map<IntegrityMode, ModulePathProcess.Result> run(String scenario) {
        Path database = workspace.resolve(scenario).resolve("database");
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, database,
                (space, directory, options) -> SchemaEvolutionFixture.run(space, directory, options),
                "scenario=" + scenario);
        results.forEach((mode, result) -> assertEquals(mode.name(), result.property("mode.name"),
                "The fixture must echo the integrity mode it actually ran"));
        return results;
    }
}
