package org.ozimdb.api;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.Database;
import org.ozim.db.api.DatabaseBuilder;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.api.config.ModuleOpeningPolicy;
import org.ozim.db.api.exception.ConfigurationException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.index.Tokenizer;
import org.ozim.db.api.index.TokenizerId;
import org.ozim.db.api.integrity.IntegrityConfig;

class CoreDatabaseBuilderAcceptanceTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void defaultsAreImmutableAndOpenPerformsNoIo(@TempDir Path directory) throws Exception {
        Path databaseDirectory = directory.resolve("missing-parent").resolve("database");
        DatabaseBuilder original = Database.builder(databaseDirectory);
        DatabaseBuilder changed = original
                .leaseTimeout(Duration.ofSeconds(1))
                .writerTimeout(Duration.ofSeconds(2));

        assertNotSame(original, changed);
        assertEquals(Duration.ofSeconds(10), duration(original, "leaseTimeout"));
        assertEquals(Duration.ofSeconds(30), duration(original, "writerTimeout"));
        assertEquals(Duration.ofSeconds(1), duration(changed, "leaseTimeout"));
        assertEquals(Duration.ofSeconds(2), duration(changed, "writerTimeout"));
        assertSame(DurabilityProfile.strictLocal(), field(original, "durabilityProfile"));
        assertSame(IntegrityConfig.none(), field(original, "integrity"));

        ConfigurationException builderFailure = assertThrows(
                ConfigurationException.class, original::open);
        assertEquals(ErrorCode.INVALID_CONFIGURATION, builderFailure.code());
        assertEquals("open", builderFailure.operation());
        assertEquals(databaseDirectory, builderFailure.context().directory());
        assertFalse(Files.exists(databaseDirectory.getParent()));
        assertTrue(builderFailure.getMessage().contains("engine provider"),
                "the failure must name the missing engine provider: " + builderFailure.getMessage());

        ConfigurationException shortcutFailure = assertThrows(
                ConfigurationException.class, () -> Database.open(databaseDirectory));
        assertEquals(ErrorCode.INVALID_CONFIGURATION, shortcutFailure.code());
        assertEquals("open", shortcutFailure.operation());
        assertFalse(Files.exists(databaseDirectory.getParent()));
    }

    @Test
    void everyConfigurationMethodReturnsAnIndependentBuilder() throws Exception {
        DatabaseBuilder original = Database.builder(temporaryDirectory.resolve("database"));
        ModuleOpeningPolicy policy = ModuleOpeningPolicy.builder().build();

        assertNotSame(original, original.leaseTimeout(Duration.ZERO));
        assertNotSame(original, original.writerTimeout(Duration.ZERO));
        assertNotSame(original, original.durabilityProfile(DurabilityProfile.strictLocal()));
        assertNotSame(original, original.adapter(adapter(AdapterId.of("one"), 1)));
        assertNotSame(original, original.tokenizer(tokenizer(TokenizerId.of("one"))));
        assertNotSame(original, original.moduleOpening(policy));
        assertNotSame(original, original.integrity(IntegrityConfig.none()));

        assertEquals(Duration.ofSeconds(10), duration(original, "leaseTimeout"));
        assertEquals(Duration.ofSeconds(30), duration(original, "writerTimeout"));
        assertTrue(registry(original, "adapters").isEmpty());
        assertTrue(registry(original, "tokenizers").isEmpty());
    }

    @Test
    void nullAndNegativeBuilderArgumentsAreRejected() {
        DatabaseBuilder builder = Database.builder(temporaryDirectory.resolve("database"));

        assertThrows(IllegalArgumentException.class, () -> Database.builder(null));
        assertThrows(IllegalArgumentException.class, () -> builder.leaseTimeout(null));
        assertThrows(IllegalArgumentException.class, () -> builder.writerTimeout(null));
        assertThrows(IllegalArgumentException.class, () -> builder.leaseTimeout(Duration.ofNanos(-1)));
        assertThrows(IllegalArgumentException.class, () -> builder.writerTimeout(Duration.ofSeconds(-1)));
        assertThrows(IllegalArgumentException.class, () -> builder.durabilityProfile(null));
        assertThrows(IllegalArgumentException.class, () -> builder.adapter(null));
        assertThrows(IllegalArgumentException.class, () -> builder.tokenizer(null));
        assertThrows(IllegalArgumentException.class, () -> builder.moduleOpening(null));
        assertThrows(IllegalArgumentException.class, () -> builder.integrity(null));

        assertDoesNotThrow(() -> builder.leaseTimeout(Duration.ZERO));
        assertDoesNotThrow(() -> builder.writerTimeout(Duration.ZERO));
    }

    @Test
    void duplicateAdapterAndTokenizerIdsUseConfigurationCodes() {
        DatabaseBuilder builder = Database.builder(temporaryDirectory.resolve("database"));
        AdapterId adapterId = AdapterId.of("same-adapter");
        TokenizerId tokenizerId = TokenizerId.of("same-tokenizer");

        DatabaseBuilder withAdapter = builder.adapter(adapter(adapterId, 1));
        ConfigurationException adapterFailure = assertThrows(
                ConfigurationException.class,
                () -> withAdapter.adapter(adapter(adapterId, 2)));
        assertEquals(ErrorCode.DUPLICATE_ADAPTER, adapterFailure.code());
        assertEquals(adapterId, adapterFailure.context().adapterId());

        DatabaseBuilder withTokenizer = builder.tokenizer(tokenizer(tokenizerId));
        ConfigurationException tokenizerFailure = assertThrows(
                ConfigurationException.class,
                () -> withTokenizer.tokenizer(tokenizer(tokenizerId)));
        assertEquals(ErrorCode.DUPLICATE_TOKENIZER, tokenizerFailure.code());
        assertEquals(tokenizerId, tokenizerFailure.context().tokenizerId());
    }

    @Test
    void invalidExtensionMetadataIsRejectedBeforeOpen() {
        DatabaseBuilder builder = Database.builder(temporaryDirectory.resolve("database"));

        assertThrows(IllegalArgumentException.class, () -> builder.adapter(adapter(null, 1)));
        assertThrows(IllegalArgumentException.class, () -> builder.adapter(adapter(AdapterId.of("zero"), 0)));
        assertThrows(IllegalArgumentException.class, () -> builder.tokenizer(tokenizer(null)));
    }

    @Test
    @SuppressWarnings("unchecked")
    void registriesAreSnapshottedAndUnmodifiable() throws Exception {
        DatabaseBuilder original = Database.builder(temporaryDirectory.resolve("database"));
        DatabaseBuilder first = original.adapter(adapter(AdapterId.of("first"), 1));
        DatabaseBuilder second = first
                .adapter(adapter(AdapterId.of("second"), 1))
                .tokenizer(tokenizer(TokenizerId.of("first")));

        assertTrue(registry(original, "adapters").isEmpty());
        assertEquals(1, registry(first, "adapters").size());
        assertEquals(2, registry(second, "adapters").size());
        assertTrue(registry(first, "tokenizers").isEmpty());
        assertEquals(1, registry(second, "tokenizers").size());

        Map<Object, Object> adapters = registry(second, "adapters");
        Map<Object, Object> tokenizers = registry(second, "tokenizers");
        assertThrows(UnsupportedOperationException.class,
                () -> adapters.put(AdapterId.of("probe"), adapter(AdapterId.of("probe"), 1)));
        assertThrows(UnsupportedOperationException.class,
                () -> tokenizers.put(TokenizerId.of("probe"), tokenizer(TokenizerId.of("probe"))));
    }

    private static Duration duration(DatabaseBuilder builder, String name) throws Exception {
        return (Duration) field(builder, name);
    }

    @SuppressWarnings("unchecked")
    private static Map<Object, Object> registry(DatabaseBuilder builder, String name) throws Exception {
        return (Map<Object, Object>) field(builder, name);
    }

    private static Object field(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    @SuppressWarnings("unchecked")
    private static TypeAdapter<?> adapter(AdapterId id, int version) {
        return (TypeAdapter<?>) Proxy.newProxyInstance(
                TypeAdapter.class.getClassLoader(),
                new Class<?>[] {TypeAdapter.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "id" -> id;
                    case "version" -> version;
                    case "equals" -> proxy == arguments[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "adapter:" + id;
                    default -> null;
                });
    }

    private static Tokenizer tokenizer(TokenizerId id) {
        return (Tokenizer) Proxy.newProxyInstance(
                Tokenizer.class.getClassLoader(),
                new Class<?>[] {Tokenizer.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "id" -> id;
                    case "equals" -> proxy == arguments[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "tokenizer:" + id;
                    default -> null;
                });
    }
}
