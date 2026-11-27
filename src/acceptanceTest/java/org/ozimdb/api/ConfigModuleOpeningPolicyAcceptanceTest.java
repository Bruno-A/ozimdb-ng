package org.ozimdb.api;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.api.config.DurabilityUnsupportedReason;
import org.ozim.db.api.config.ModuleOpeningPolicy;

class ConfigModuleOpeningPolicyAcceptanceTest {
    @Test
    void durabilityProfileHasOnlyTheStrictLocalFactory() {
        assertSame(DurabilityProfile.strictLocal(), DurabilityProfile.strictLocal());
        assertEquals("strictLocal", DurabilityProfile.strictLocal().toString());
        assertEquals(0, DurabilityProfile.class.getConstructors().length);
        assertArrayEquals(
                new DurabilityUnsupportedReason[] {DurabilityUnsupportedReason.WINDOWS_DIRECTORY_SYNC_UNAVAILABLE},
                DurabilityUnsupportedReason.values());
    }

    @Test
    void packageSyntaxIsValidatedBeforeRegistration() {
        ModuleOpeningPolicy.Builder builder = ModuleOpeningPolicy.builder();
        String[] invalid = {null, "", ".", ".model", "model.", "model..field", "1model", "model-field",
                "model/field", "model field", "class", "model.class", "_"};

        for (String packageName : invalid) {
            assertThrows(IllegalArgumentException.class,
                    () -> builder.open(Object.class.getModule(), packageName), packageName);
        }
        assertThrows(IllegalArgumentException.class, () -> builder.open(null, "valid.package"));
        assertDoesNotThrow(() -> builder.open(Object.class.getModule(), "org.ozimdb.model"));
        assertDoesNotThrow(() -> builder.open(Object.class.getModule(), "$model._state"));
        assertDoesNotThrow(() -> builder.open(Object.class.getModule(), "café.modèle"));
    }

    @Test
    void unnamedModulesAreAcceptedAsNoOp() throws Exception {
        Module unnamed = getClass().getClassLoader().getUnnamedModule();
        ModuleOpeningPolicy.Builder builder = ModuleOpeningPolicy.builder();
        ModuleOpeningPolicy.Builder changed = builder.open(unnamed, "org.ozimdb.api");

        assertFalse(unnamed.isNamed());
        assertNotSame(builder, changed);
        assertTrue(openings(changed.build()).isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    void policiesAndBuildersDefensivelyCopyTheirRegistries() throws Exception {
        Module module = Object.class.getModule();
        ModuleOpeningPolicy.Builder original = ModuleOpeningPolicy.builder();
        ModuleOpeningPolicy.Builder first = original.open(module, "org.ozimdb.api");
        ModuleOpeningPolicy.Builder second = first.open(module, "org.ozimdb.api.config");
        ModuleOpeningPolicy firstPolicy = first.build();
        ModuleOpeningPolicy secondPolicy = second.build();

        assertNotSame(original, first);
        assertNotSame(first, second);
        assertTrue(openings(original.build()).isEmpty());
        assertEquals(Set.of("org.ozimdb.api"), openings(firstPolicy).get(module));
        assertEquals(Set.of("org.ozimdb.api", "org.ozimdb.api.config"), openings(secondPolicy).get(module));

        Map<Module, Set<String>> copied = openings(secondPolicy);
        Set<String> packages = copied.get(module);
        assertThrows(UnsupportedOperationException.class, () -> copied.put(module, Set.of()));
        assertThrows(UnsupportedOperationException.class, () -> packages.add("another.package"));
    }

    @Test
    void buildingAPolicyNeverCallsModuleAddOpens() throws Exception {
        Module module = Object.class.getModule();
        Module observer = ModuleLayer.boot().findModule("java.sql").orElseThrow();
        String packageName = "org.ozimdb.api.moduleopening.probe";

        assertFalse(module.isOpen(packageName, observer));
        ModuleOpeningPolicy.builder().open(module, packageName).build();
        assertFalse(module.isOpen(packageName, observer));
    }

    @SuppressWarnings("unchecked")
    private static Map<Module, Set<String>> openings(ModuleOpeningPolicy policy) throws Exception {
        Field field = policy.getClass().getDeclaredField("openingsByModule");
        field.setAccessible(true);
        return (Map<Module, Set<String>>) field.get(policy);
    }
}
