package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.lang.module.ModuleReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class ModuleManifestAcceptanceTest {

    private static final Map<String, String> EXPECTED_MODULES =
            Map.ofEntries(
                    Map.entry("ozimdb-api", "ozimdb.api"),
                    Map.entry("ozimdb-internal-schema", "ozimdb.internal.schema"),
                    Map.entry("ozimdb-internal-storage", "ozimdb.internal.storage"),
                    Map.entry("ozimdb-internal-query", "ozimdb.internal.query"),
                    Map.entry("ozimdb-internal-history", "ozimdb.internal.history"),
                    Map.entry("ozimdb-internal-crypto", "ozimdb.internal.crypto"),
                    Map.entry("ozimdb-internal-engine", "ozimdb.internal.engine"),
                    Map.entry("ozimdb", "ozimdb"),
                    Map.entry("ozimdb-cli", "ozimdb.cli"),
                    Map.entry("ozimdb-test-support", "ozimdb.test.support"),
                    Map.entry("ozimdb-examples", "ozimdb.examples"));

    @Test
    void moduleManifestAgreesWithEveryNamedModuleDescriptor() throws IOException {
        String manifest = Files.readString(evidenceDirectory().resolve("module-manifest.json"));
        long moduleCount = Pattern.compile("\"automatic\"\\s*:")
                .matcher(manifest)
                .results()
                .count();
        assertEquals(11, moduleCount);

        for (Map.Entry<String, String> expected : EXPECTED_MODULES.entrySet()) {
            Path artifact = artifact(expected.getKey());
            ModuleReference reference = ModuleFinder.of(artifact).find(expected.getValue())
                    .orElseThrow(() -> new AssertionError("Missing named module " + expected.getValue()));
            ModuleDescriptor descriptor = reference.descriptor();
            String module = moduleObject(manifest, descriptor.name());

            assertTrue(hasField(module, "name", descriptor.name()));
            assertTrue(hasField(module, "automatic", Boolean.toString(descriptor.isAutomatic())));
            assertTrue(hasField(module, "open", Boolean.toString(descriptor.isOpen())));
            for (ModuleDescriptor.Requires requirement : descriptor.requires()) {
                List<String> modifiers = requirement.modifiers().stream()
                        .map(modifier -> modifier.toString().toLowerCase(Locale.ROOT))
                        .sorted()
                        .toList();
                assertTrue(module.contains("{\"modifiers\":" + jsonStrings(modifiers)
                        + ",\"name\":\"" + requirement.name() + "\"}"),
                        descriptor.name() + " requires " + requirement.name() + " with " + modifiers
                                + "; manifest object: " + module);
            }
            for (ModuleDescriptor.Exports export : descriptor.exports()) {
                assertTrue(module.contains("{\"source\":\"" + export.source() + "\",\"targets\":"
                        + jsonStrings(export.targets().stream().sorted().toList()) + "}"));
            }
            for (String service : descriptor.uses()) {
                assertTrue(hasArrayItem(module, "uses", service));
            }
            for (ModuleDescriptor.Provides provider : descriptor.provides()) {
                assertTrue(module.contains("{\"providers\":"
                        + jsonStrings(provider.providers().stream().sorted().toList())
                        + ",\"service\":\"" + provider.service() + "\"}"));
            }
            for (String packageName : descriptor.packages()) {
                assertTrue(hasArrayItem(module, "packages", packageName));
            }
            descriptor.mainClass().ifPresent(mainClass -> assertTrue(hasField(module, "mainClass", mainClass)));
        }

        assertTrue(hasField(manifest, "schemaVersion", "1"));
        assertFalse(Pattern.compile("\"(?:path|file|jar|generatedAt|timestamp|sha256|hash)\"\\s*:")
                .matcher(manifest)
                .find());
        assertFalse(manifest.contains(repositoryDirectory().toString()));
    }

    @Test
    void moduleManifestGenerationIsByteForByteDeterministic() throws IOException {
        String expected = Files.readString(evidenceDirectory().resolve("module-manifest.json"));
        Set<Path> jars = new TreeSet<>();
        EXPECTED_MODULES.keySet().stream()
                .sorted()
                .map(ModuleManifestAcceptanceTest::artifact)
                .forEach(jars::add);

        String first = JsonSupport.write(ModuleManifest.create(jars)) + "\n";
        String second = JsonSupport.write(ModuleManifest.create(jars)) + "\n";

        assertEquals(expected, first);
        assertEquals(first, second);
    }

    private static Path artifact(String projectName) {
        String artifact = System.getProperty("ozimdb.module." + projectName);
        assertNotNull(artifact, "Missing artifact path for " + projectName);
        return Path.of(artifact);
    }

    private static Path evidenceDirectory() {
        return Path.of(System.getProperty("ozimdb.evidenceDirectory", "build/evidence"));
    }

    private static Path repositoryDirectory() {
        return Path.of(System.getProperty("ozimdb.repositoryDirectory", "."));
    }

    private static String jsonStrings(List<String> values) {
        String joined = values.stream()
                .map(value -> "\"" + value + "\"")
                .reduce((left, right) -> left + "," + right)
                .orElse("");
        return "[" + joined + "]";
    }

    private static String moduleObject(String json, String moduleName) {
        String marker = "\"name\":\"" + moduleName + "\"";
        int offset = 0;
        while ((offset = json.indexOf(marker, offset)) >= 0) {
            int start = json.lastIndexOf('{', offset);
            while (start >= 0) {
                int end = objectEnd(json, start);
                if (end > offset) {
                    String candidate = json.substring(start, end);
                    if (candidate.contains("\"automatic\":")) {
                        return candidate;
                    }
                    break;
                }
                start = json.lastIndexOf('{', start - 1);
            }
            offset += marker.length();
        }
        throw new AssertionError("Missing module manifest object for " + moduleName);
    }

    private static int objectEnd(String json, int start) {
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int index = start; index < json.length(); index++) {
            char character = json.charAt(index);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (character == '\\') {
                    escaped = true;
                } else if (character == '"') {
                    inString = false;
                }
                continue;
            }
            if (character == '"') {
                inString = true;
            } else if (character == '{') {
                depth++;
            } else if (character == '}' && --depth == 0) {
                return index + 1;
            }
        }
        return -1;
    }

    private static boolean hasArrayItem(String json, String arrayName, String expectedItem) {
        return Pattern.compile("\"" + Pattern.quote(arrayName) + "\"\\s*:\\s*\\[[^]]*\""
                        + Pattern.quote(expectedItem) + "\"",
                Pattern.DOTALL)
                .matcher(json)
                .find();
    }

    private static boolean hasField(String json, String name, String expectedValue) {
        return Pattern.compile("\"" + Pattern.quote(name) + "\"\\s*:\\s*\"?"
                        + Pattern.quote(expectedValue) + "\"?")
                .matcher(json)
                .find();
    }
}
