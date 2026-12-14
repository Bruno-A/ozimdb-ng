package org.ozim.db.api;

import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.api.config.ModuleOpeningPolicy;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.api.exception.ConfigurationException;
import org.ozim.db.api.exception.DurabilityException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.IntegrityException;
import org.ozim.db.api.exception.LifecycleException;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.internal.EngineBootstrap;
import org.ozim.db.api.internal.EngineProvider;
import org.ozim.db.api.internal.ModuleOpening;
import org.ozim.db.api.internal.PlatformPreflight;
import org.ozim.db.api.index.Tokenizer;
import org.ozim.db.api.index.TokenizerId;
import org.ozim.db.api.integrity.IntegrityConfig;

/**
 * An immutable builder of database configuration.
 *
 * <p>Every configuration method returns a new builder and leaves the receiver
 * unchanged. Registration copies the adapter and tokenizer registries; extension
 * instances themselves are retained as supplied.</p>
 */
public final class DatabaseBuilder {
    private static final Duration DEFAULT_LEASE_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration DEFAULT_WRITER_TIMEOUT = Duration.ofSeconds(30);

    private final Path directory;
    private final Duration leaseTimeout;
    private final Duration writerTimeout;
    private final DurabilityProfile durabilityProfile;
    private final Map<AdapterId, TypeAdapter<?>> adapters;
    private final Map<TokenizerId, Tokenizer> tokenizers;
    private final ModuleOpeningPolicy moduleOpening;
    private final IntegrityConfig integrity;
    private final List<SchemaDefinition> schemas;

    DatabaseBuilder(Path directory) {
        if (directory == null) {
            throw new IllegalArgumentException("Database directory cannot be null");
        }
        this.directory = directory;
        this.leaseTimeout = DEFAULT_LEASE_TIMEOUT;
        this.writerTimeout = DEFAULT_WRITER_TIMEOUT;
        this.durabilityProfile = DurabilityProfile.strictLocal();
        this.adapters = Map.of();
        this.tokenizers = Map.of();
        this.moduleOpening = ModuleOpeningPolicy.builder().build();
        this.integrity = IntegrityConfig.none();
        this.schemas = List.of();
    }

    private DatabaseBuilder(
            Path directory,
            Duration leaseTimeout,
            Duration writerTimeout,
            DurabilityProfile durabilityProfile,
            Map<AdapterId, TypeAdapter<?>> adapters,
            Map<TokenizerId, Tokenizer> tokenizers,
            ModuleOpeningPolicy moduleOpening,
            IntegrityConfig integrity,
            List<SchemaDefinition> schemas) {
        this.directory = directory;
        this.leaseTimeout = leaseTimeout;
        this.writerTimeout = writerTimeout;
        this.durabilityProfile = durabilityProfile;
        this.adapters = Map.copyOf(adapters);
        this.tokenizers = Map.copyOf(tokenizers);
        this.moduleOpening = moduleOpening;
        this.integrity = integrity;
        this.schemas = List.copyOf(schemas);
    }

    /**
     * Returns a builder using the supplied lease timeout.
     *
     * @param timeout a non-null, non-negative timeout
     * @return a new immutable builder
     * @throws IllegalArgumentException if the timeout is null or negative
     */
    public DatabaseBuilder leaseTimeout(Duration timeout) {
        validateDuration(timeout, "Lease timeout");
        return new DatabaseBuilder(directory, timeout, writerTimeout, durabilityProfile,
                adapters, tokenizers, moduleOpening, integrity, schemas);
    }

    /**
     * Returns a builder using the supplied writer timeout.
     *
     * @param timeout a non-null, non-negative timeout
     * @return a new immutable builder
     * @throws IllegalArgumentException if the timeout is null or negative
     */
    public DatabaseBuilder writerTimeout(Duration timeout) {
        validateDuration(timeout, "Writer timeout");
        return new DatabaseBuilder(directory, leaseTimeout, timeout, durabilityProfile,
                adapters, tokenizers, moduleOpening, integrity, schemas);
    }

    /**
     * Returns a builder using the supplied durability profile.
     *
     * @param profile a non-null durability profile
     * @return a new immutable builder
     * @throws IllegalArgumentException if the profile is null
     */
    public DatabaseBuilder durabilityProfile(DurabilityProfile profile) {
        if (profile == null) {
            throw new IllegalArgumentException("Durability profile cannot be null");
        }
        return new DatabaseBuilder(directory, leaseTimeout, writerTimeout, profile,
                adapters, tokenizers, moduleOpening, integrity, schemas);
    }

    /**
     * Registers one executable adapter version.
     *
     * @param adapter a non-null adapter with a stable, non-null positive version
     * @return a new immutable builder
     * @throws IllegalArgumentException if the adapter or its registration metadata
     *         is invalid
     * @throws ConfigurationException with {@link ErrorCode#DUPLICATE_ADAPTER} when
     *         the adapter identity is already registered
     */
    public DatabaseBuilder adapter(TypeAdapter<?> adapter) {
        if (adapter == null) {
            throw new IllegalArgumentException("Adapter cannot be null");
        }
        AdapterId id = adapter.id();
        if (id == null) {
            throw new IllegalArgumentException("Adapter ID cannot be null");
        }
        if (adapter.version() <= 0) {
            throw new IllegalArgumentException("Adapter version must be positive");
        }
        if (adapters.containsKey(id)) {
            throw duplicateAdapter(id);
        }

        Map<AdapterId, TypeAdapter<?>> copy = new HashMap<>(adapters);
        copy.put(id, adapter);
        return new DatabaseBuilder(directory, leaseTimeout, writerTimeout, durabilityProfile,
                copy, tokenizers, moduleOpening, integrity, schemas);
    }

    /**
     * Registers one deterministic tokenizer.
     *
     * @param tokenizer a non-null tokenizer with a stable, non-null identity
     * @return a new immutable builder
     * @throws IllegalArgumentException if the tokenizer or its identity is invalid
     * @throws ConfigurationException with {@link ErrorCode#DUPLICATE_TOKENIZER} when
     *         the tokenizer identity is already registered
     */
    public DatabaseBuilder tokenizer(Tokenizer tokenizer) {
        if (tokenizer == null) {
            throw new IllegalArgumentException("Tokenizer cannot be null");
        }
        TokenizerId id = tokenizer.id();
        if (id == null) {
            throw new IllegalArgumentException("Tokenizer ID cannot be null");
        }
        if (tokenizers.containsKey(id)) {
            throw duplicateTokenizer(id);
        }

        Map<TokenizerId, Tokenizer> copy = new HashMap<>(tokenizers);
        copy.put(id, tokenizer);
        return new DatabaseBuilder(directory, leaseTimeout, writerTimeout, durabilityProfile,
                adapters, copy, moduleOpening, integrity, schemas);
    }

    /**
     * Returns a builder using the supplied immutable module-opening policy.
     *
     * @param policy a non-null policy
     * @return a new immutable builder
     * @throws IllegalArgumentException if the policy is null
     */
    public DatabaseBuilder moduleOpening(ModuleOpeningPolicy policy) {
        if (policy == null) {
            throw new IllegalArgumentException("Module-opening policy cannot be null");
        }
        return new DatabaseBuilder(directory, leaseTimeout, writerTimeout, durabilityProfile,
                adapters, tokenizers, policy, integrity, schemas);
    }

    /**
     * Returns a builder using the supplied immutable integrity configuration.
     *
     * @param config a non-null integrity configuration
     * @return a new immutable builder
     * @throws IllegalArgumentException if the configuration is null
     */
    public DatabaseBuilder integrity(IntegrityConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("Integrity configuration cannot be null");
        }
        return new DatabaseBuilder(directory, leaseTimeout, writerTimeout, durabilityProfile,
                adapters, tokenizers, moduleOpening, config, schemas);
    }

    /**
     * Returns a builder that startup-registers one schema definition when the
     * database opens.
     *
     * <p>Startup registration reconstructs the Runtime Java Binding of an
     * already-retained class without persisting accessor names or consuming a
     * transaction, so an ordinary read transaction can hydrate durable state
     * after reopen. Every supplied definition must match its retained
     * descriptor exactly; drift, a missing retained descriptor, or a
     * classloader conflict fails the open atomically. A startup definition may
     * also carry a {@code MigrationPath} to bind that path's executable
     * upcasters for the reopened handle, provided the path matches a retained
     * durable path exactly — steps included; a mismatched or never-retained
     * path fails the open atomically. Objects whose retained paths have no
     * bound executable in the reopened handle fail hydration with
     * {@code UPCASTER_MISSING} without affecting raw recovery or unaffected
     * reads. First registration of a
     * new class remains a write-transaction operation.</p>
     *
     * @param definition a non-null schema definition
     * @return a new immutable builder
     * @throws IllegalArgumentException if the definition is null
     */
    public DatabaseBuilder schema(SchemaDefinition definition) {
        if (definition == null) {
            throw new IllegalArgumentException("Schema definition cannot be null");
        }
        List<SchemaDefinition> copy = new ArrayList<>(schemas);
        copy.add(definition);
        return new DatabaseBuilder(directory, leaseTimeout, writerTimeout, durabilityProfile,
                adapters, tokenizers, moduleOpening, integrity, copy);
    }

    /**
     * Validates this builder and opens the database.
     *
     * <p>The configuration is validated first, then the platform preflight
     * rejects a durability profile the platform cannot honor, then exactly one
     * engine provider is resolved, then the declared module-opening policy is
     * applied, and finally the engine creates the database. No filesystem side
     * effect occurs before the platform preflight succeeds.</p>
     *
     * @return the open database
     * @throws ConfigurationException with {@link ErrorCode#INVALID_CONFIGURATION}
     *         when validation fails or no single engine provider is resolvable,
     *         with {@link ErrorCode#INVALID_DATABASE_DIRECTORY} when the target
     *         path is unusable, with {@link ErrorCode#CREATION_INCOMPLETE} when a
     *         genesis pair is partial or unprovable, and with
     *         {@link ErrorCode#INVALID_INTEGRITY_CONFIGURATION} when the
     *         configured mode differs from the existing database
     * @throws LifecycleException with {@link ErrorCode#DATABASE_BUSY} when a live
     *         Directory Lease is held
     * @throws DurabilityException with {@link ErrorCode#DURABILITY_UNSUPPORTED}
     *         when the platform cannot provide the required durability, or with
     *         {@link ErrorCode#IO_ERROR}, {@link ErrorCode#CORRUPTION_DETECTED},
     *         {@link ErrorCode#PUBLICATION_FAILED}, or
     *         {@link ErrorCode#UNKNOWN_PUBLICATION_OUTCOME} on a storage failure
     * @throws IntegrityException with {@link ErrorCode#CRYPTO_UNAVAILABLE},
     *         {@link ErrorCode#KEY_CONFIGURATION_INVALID},
     *         {@link ErrorCode#SIGNING_FAILED}, or
     *         {@link ErrorCode#VERIFICATION_FAILED} in signed mode
     * @throws SchemaException with {@link ErrorCode#MODULE_NOT_OPEN} when a
     *         declared package is not open to {@code ozimdb.api}, or with
     *         {@link ErrorCode#INVALID_SCHEMA_DEFINITION} /
     *         {@link ErrorCode#SCHEMA_VERSION_CONFLICT} when a startup schema
     *         definition has no retained descriptor or drifts from it
     */
    public Database open() {
        validateConfiguration();
        PlatformPreflight.requireSupportedPlatform(durabilityProfile, directory);
        EngineProvider provider = EngineBootstrap.requireExactlyOne(directory);
        ModuleOpening.apply(moduleOpening, provider);
        return provider.create(this);
    }

    private void validateConfiguration() {
        validateDuration(leaseTimeout, "Lease timeout");
        validateDuration(writerTimeout, "Writer timeout");
        if (directory == null || durabilityProfile == null || moduleOpening == null || integrity == null) {
            throw invalidConfiguration("Required configuration is missing");
        }

        Set<AdapterId> adapterIds = new HashSet<>();
        for (Map.Entry<AdapterId, TypeAdapter<?>> registration : adapters.entrySet()) {
            TypeAdapter<?> adapter = registration.getValue();
            AdapterId currentId = adapter == null ? null : adapter.id();
            if (currentId == null || !registration.getKey().equals(currentId)
                    || adapter.version() <= 0) {
                throw invalidConfiguration("Adapter registration is invalid");
            }
            if (!adapterIds.add(currentId)) {
                throw duplicateAdapter(currentId);
            }
        }

        Set<TokenizerId> tokenizerIds = new HashSet<>();
        for (Map.Entry<TokenizerId, Tokenizer> registration : tokenizers.entrySet()) {
            Tokenizer tokenizer = registration.getValue();
            TokenizerId currentId = tokenizer == null ? null : tokenizer.id();
            if (currentId == null || !registration.getKey().equals(currentId)) {
                throw invalidConfiguration("Tokenizer registration is invalid");
            }
            if (!tokenizerIds.add(currentId)) {
                throw duplicateTokenizer(currentId);
            }
        }
    }

    private ConfigurationException invalidConfiguration(String message) {
        return new ConfigurationException(
                ErrorCode.INVALID_CONFIGURATION,
                "open",
                new ConfigurationException.Context(directory, null, null, null),
                message,
                null);
    }

    private ConfigurationException duplicateAdapter(AdapterId id) {
        return new ConfigurationException(
                ErrorCode.DUPLICATE_ADAPTER,
                "adapter",
                new ConfigurationException.Context(directory, id, null, null),
                "Duplicate adapter ID: " + id,
                null);
    }

    private ConfigurationException duplicateTokenizer(TokenizerId id) {
        return new ConfigurationException(
                ErrorCode.DUPLICATE_TOKENIZER,
                "tokenizer",
                new ConfigurationException.Context(directory, null, id, null),
                "Duplicate tokenizer ID: " + id,
                null);
    }

    private static void validateDuration(Duration timeout, String label) {
        if (timeout == null) {
            throw new IllegalArgumentException(label + " cannot be null");
        }
        if (timeout.isNegative()) {
            throw new IllegalArgumentException(label + " cannot be negative");
        }
    }
}
