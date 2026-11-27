package org.ozimdb.api;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class PackageDocumentationAcceptanceTest {

    private static final List<String> PUBLIC_PACKAGES = List.of(
            "org.ozim.db.api",
            "org.ozim.db.api.config",
            "org.ozim.db.api.query",
            "org.ozim.db.api.schema",
            "org.ozim.db.api.adapter",
            "org.ozim.db.api.index",
            "org.ozim.db.api.integrity",
            "org.ozim.db.api.history",
            "org.ozim.db.api.exception");

    @Test
    void everyPublicPackageDocumentsContractPolicies() throws IOException {
        Path repository = Path.of(System.getProperty("ozimdb.repositoryDirectory", "."));
        Path sourceRoot = repository.resolve("ozimdb-api/src/main/java");
        for (String packageName : PUBLIC_PACKAGES) {
            Path packageInfo = sourceRoot.resolve(packageName.replace('.', '/')).resolve("package-info.java");
            assertTrue(Files.isRegularFile(packageInfo), "Missing package documentation: " + packageInfo);
            String docs = Files.readString(packageInfo).toLowerCase(java.util.Locale.ROOT);
            assertTrue(docs.contains("scope"), packageName + " must document scope");
            assertTrue(docs.contains("compatib"), packageName + " must document compatibility");
            assertTrue(docs.contains("null"), packageName + " must document null policy");
            assertTrue(docs.contains("thread"), packageName + " must document threading");
            assertTrue(docs.contains("lifecycle"), packageName + " must document lifecycle");
            assertTrue(docs.contains("extension"), packageName + " must document extension rules");
        }
    }
}
