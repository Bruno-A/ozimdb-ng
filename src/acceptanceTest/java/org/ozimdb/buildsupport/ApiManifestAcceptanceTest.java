package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ApiManifestAcceptanceTest {

    private static final List<String> PUBLIC_PACKAGES = List.of(
            "org.ozim.db.api",
            "org.ozim.db.api.adapter",
            "org.ozim.db.api.config",
            "org.ozim.db.api.exception",
            "org.ozim.db.api.history",
            "org.ozim.db.api.index",
            "org.ozim.db.api.integrity",
            "org.ozim.db.api.query",
            "org.ozim.db.api.schema");

    private static final String EMPTY_MANIFEST = """
            {"schemaVersion":1,"artifact":"ozimdb-api","packages":["org.ozim.db.api"],"types":[]}
            """;

    private static final String VALUE_TYPE_MANIFEST = """
            {"schemaVersion":1,"artifact":"ozimdb-api","packages":["org.ozim.db.api"],"types":[
              {"name":"example.Value","kind":"class","modifiers":["final","public"],
               "interfaces":[],"typeParameters":[],"constructors":[],"fields":[],"methods":[],
               "recordComponents":[],"enumConstants":[]}
            ]}
            """;

    private static final String EMPTY_INTERFACE_MANIFEST = """
            {"schemaVersion":1,"artifact":"ozimdb-api","packages":["org.ozim.db.api"],"types":[
              {"name":"example.Capability","kind":"interface","modifiers":["public","abstract"],
               "interfaces":[],"typeParameters":[],"constructors":[],"fields":[],"methods":[],
               "recordComponents":[],"enumConstants":[]}
            ]}
            """;

    private static final String ABSTRACT_METHOD_MANIFEST = """
            {"schemaVersion":1,"artifact":"ozimdb-api","packages":["org.ozim.db.api"],"types":[
              {"name":"example.Capability","kind":"interface","modifiers":["public","abstract"],
               "interfaces":[],"typeParameters":[],"constructors":[],"fields":[],
               "methods":[{"name":"run","descriptor":"()V","parameterDescriptor":"()",
                           "genericSignature":"()void","modifiers":["abstract","public"],
                           "typeParameters":[],"throws":[],"checkedThrows":[]}],
               "recordComponents":[],"enumConstants":[]}
            ]}
            """;

    @Test
    void apiManifestContainsExactlyTheNinePublicPackagesAndReflectedMembers() throws IOException {
        String manifest = Files.readString(evidenceDirectory().resolve("api-manifest.json"));
        String expectedPackages = PUBLIC_PACKAGES.stream()
                .map(name -> "\"" + name + "\"")
                .reduce((left, right) -> left + "," + right)
                .orElseThrow();

        assertTrue(manifest.contains("\"packages\":[" + expectedPackages + "]"));
        assertTrue(hasField(manifest, "schemaVersion", "1"));
        assertTrue(hasField(manifest, "artifact", "ozimdb-api"));
        assertTrue(hasField(manifest, "name", "org.ozim.db.api.TransactionId"));
        assertTrue(hasField(manifest, "descriptor", "(J)Lorg/ozim/db/api/TransactionId;"));
        assertTrue(hasField(manifest, "descriptor", "(Ljava/lang/String;)Lorg/ozim/db/api/TransactionId;"));
        assertTrue(hasField(manifest, "name", "org.ozim.db.api.schema.IRValue$BooleanValue"));
        assertTrue(hasField(manifest, "name", "org.ozim.db.api.exception.ErrorCode"));
        assertFalse(manifest.contains("org.ozim.db.api.internal"));
        assertFalse(Pattern.compile("\"(?:path|file|jar|generatedAt|timestamp|sha256|hash)\"\\s*:")
                .matcher(manifest)
                .find());
        assertFalse(manifest.contains(repositoryDirectory().toString()));
    }

    @Test
    void apiManifestGenerationIsByteForByteDeterministic() throws IOException {
        String expected = Files.readString(evidenceDirectory().resolve("api-manifest.json"));
        String first = JsonSupport.write(ApiManifest.create(apiJar())) + "\n";
        String second = JsonSupport.write(ApiManifest.create(apiJar())) + "\n";

        assertEquals(expected, first);
        assertEquals(first, second);
    }

    @Test
    void compatibilityEvidenceAcceptsTheUnchangedApprovedBaseline() throws IOException {
        String report = Files.readString(evidenceDirectory().resolve("api-compatibility.json"));

        assertTrue(hasField(report, "status", "compatible"));
        assertTrue(hasField(report, "violations", "0"));
        assertTrue(report.contains("\"additions\":[]"));
        assertTrue(report.contains("\"violations\":[]"));
    }

    @Test
    void compatibilityAllowsAdditions(@TempDir Path temporaryDirectory) throws IOException {
        Path baseline = temporaryDirectory.resolve("baseline.json");
        Path current = temporaryDirectory.resolve("current.json");
        Path report = temporaryDirectory.resolve("report.json");
        Files.writeString(baseline, EMPTY_MANIFEST);
        Files.writeString(current, VALUE_TYPE_MANIFEST);

        ApiCompatibility.Result result = ApiCompatibility.checkFiles(baseline, current, report);

        assertTrue(result.compatible());
        String evidence = Files.readString(report);
        assertTrue(hasField(evidence, "status", "compatible"));
        assertTrue(evidence.contains("\"kind\":\"type\""));
        assertTrue(evidence.contains("\"symbol\":\"example.Value\""));
    }

    @Test
    void compatibilityRejectsRemovedPublicTypes(@TempDir Path temporaryDirectory) throws IOException {
        Path baseline = temporaryDirectory.resolve("baseline.json");
        Path current = temporaryDirectory.resolve("current.json");
        Path report = temporaryDirectory.resolve("report.json");
        Files.writeString(baseline, VALUE_TYPE_MANIFEST);
        Files.writeString(current, EMPTY_MANIFEST);

        ApiCompatibility.Result result = ApiCompatibility.checkFiles(baseline, current, report);

        assertFalse(result.compatible());
        String evidence = Files.readString(report);
        assertTrue(hasField(evidence, "status", "incompatible"));
        assertTrue(evidence.contains("\"change\":\"removed\""));
        assertTrue(evidence.contains("\"symbol\":\"example.Value\""));
    }

    @Test
    void compatibilityRejectsNewAbstractInterfaceMethods(@TempDir Path temporaryDirectory) throws IOException {
        Path baseline = temporaryDirectory.resolve("baseline.json");
        Path current = temporaryDirectory.resolve("current.json");
        Path report = temporaryDirectory.resolve("report.json");
        Files.writeString(baseline, EMPTY_INTERFACE_MANIFEST);
        Files.writeString(current, ABSTRACT_METHOD_MANIFEST);

        ApiCompatibility.Result result = ApiCompatibility.checkFiles(baseline, current, report);

        assertFalse(result.compatible());
        String evidence = Files.readString(report);
        assertTrue(hasField(evidence, "status", "incompatible"));
        assertTrue(evidence.contains("\"change\":\"abstract-method-added\""));
        assertTrue(evidence.contains("\"symbol\":\"example.Capability#run()\""));
    }

    @Test
    void apiManifestPreservesRecordComponentAndEnumDeclarationOrder() throws IOException {
        Map<String, Object> manifest = JsonSupport.readObject(evidenceDirectory().resolve("api-manifest.json"));
        Map<String, Object> counts = JsonSupport.objectList(manifest.get("types"), "types").stream()
                .filter(type -> "org.ozim.db.api.integrity.VerificationReport$Counts".equals(type.get("name")))
                .findFirst()
                .orElseThrow();
        assertEquals(
                List.of("transactions", "mutationRecords", "segments", "checkpoints"),
                JsonSupport.objectList(counts.get("recordComponents"), "record components").stream()
                        .map(component -> component.get("name"))
                        .toList());

        Map<String, Object> errorCode = JsonSupport.objectList(manifest.get("types"), "types").stream()
                .filter(type -> "org.ozim.db.api.exception.ErrorCode".equals(type.get("name")))
                .findFirst()
                .orElseThrow();
        assertEquals(
                "INVALID_CONFIGURATION",
                JsonSupport.stringList(errorCode.get("enumConstants"), "enum constants").get(0));
    }

    @Test
    void compatibilityRejectsClosedEnumAdditions(@TempDir Path temporaryDirectory) throws IOException {
        String typeName = "org.ozim.db.api.exception.OfflineErrorCode";
        Path baseline = temporaryDirectory.resolve("baseline.json");
        Path current = temporaryDirectory.resolve("current.json");
        Path report = temporaryDirectory.resolve("report.json");
        Files.writeString(baseline, manifest(typeName, "enum", List.of(), List.of("A", "B")));
        Files.writeString(current, manifest(typeName, "enum", List.of(), List.of("A", "B", "C")));

        ApiCompatibility.Result result = ApiCompatibility.checkFiles(baseline, current, report);

        assertFalse(result.compatible());
        assertTrue(Files.readString(report).contains("closed-enum-changed"));
    }

    @Test
    void compatibilityRejectsEnumReordering(@TempDir Path temporaryDirectory) throws IOException {
        String typeName = "org.ozim.db.api.exception.ErrorCode";
        Path baseline = temporaryDirectory.resolve("baseline.json");
        Path current = temporaryDirectory.resolve("current.json");
        Path report = temporaryDirectory.resolve("report.json");
        Files.writeString(baseline, manifest(typeName, "enum", List.of(), List.of("A", "B")));
        Files.writeString(current, manifest(typeName, "enum", List.of(), List.of("B", "A")));

        ApiCompatibility.Result result = ApiCompatibility.checkFiles(baseline, current, report);

        assertFalse(result.compatible());
        assertTrue(Files.readString(report).contains("constant-order-changed"));
    }

    @Test
    void compatibilityRejectsRecordComponentReordering(@TempDir Path temporaryDirectory) throws IOException {
        Path baseline = temporaryDirectory.resolve("baseline.json");
        Path current = temporaryDirectory.resolve("current.json");
        Path report = temporaryDirectory.resolve("report.json");
        Files.writeString(baseline, manifest("example.Value", "record",
                List.of(component("first"), component("second")), List.of()));
        Files.writeString(current, manifest("example.Value", "record",
                List.of(component("second"), component("first")), List.of()));

        ApiCompatibility.Result result = ApiCompatibility.checkFiles(baseline, current, report);

        assertFalse(result.compatible());
        assertTrue(Files.readString(report).contains("components-changed"));
    }

    private static Map<String, Object> component(String name) {
        return Map.of("name", name, "type", "long");
    }

    private static String manifest(
            String typeName,
            String kind,
            List<Map<String, Object>> recordComponents,
            List<String> enumConstants) {
        Map<String, Object> type = Map.of(
                "name", typeName,
                "kind", kind,
                "modifiers", List.of("public"),
                "interfaces", List.of(),
                "typeParameters", List.of(),
                "constructors", List.of(),
                "fields", List.of(),
                "methods", List.of(),
                "recordComponents", recordComponents,
                "enumConstants", enumConstants);
        return JsonSupport.write(Map.of(
                "schemaVersion", 1,
                "artifact", "ozimdb-api",
                "packages", List.of("org.ozim.db.api"),
                "types", List.of(type)));
    }

    private static Path evidenceDirectory() {
        return Path.of(System.getProperty("ozimdb.evidenceDirectory", "build/evidence"));
    }

    private static Path repositoryDirectory() {
        return Path.of(System.getProperty("ozimdb.repositoryDirectory", "."));
    }

    private static Path apiJar() {
        String artifact = System.getProperty("ozimdb.module.ozimdb-api");
        assertNotNull(artifact, "Missing ozimdb-api artifact path");
        return Path.of(artifact);
    }

    private static boolean hasField(String json, String name, String expectedValue) {
        return Pattern.compile("\"" + Pattern.quote(name) + "\"\\s*:\\s*\"?"
                        + Pattern.quote(expectedValue) + "\"?")
                .matcher(json)
                .find();
    }
}
