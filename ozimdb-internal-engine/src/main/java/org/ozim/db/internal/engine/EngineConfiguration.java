package org.ozim.db.internal.engine;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.ozim.db.api.DatabaseBuilder;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.api.config.ModuleOpeningPolicy;
import org.ozim.db.api.integrity.IntegrityConfig;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.SigningKeyProvider;
import org.ozim.db.api.integrity.VerificationKeyProvider;
import org.ozim.db.api.index.Tokenizer;
import org.ozim.db.api.index.TokenizerId;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.api.internal.ApiInternals;

/**
 * The engine-owned snapshot of a validated database configuration.
 *
 * <p>The values are read through the API bridge so that the public builder keeps
 * its accepted surface: no configuration accessor becomes public, and no
 * consumer can observe the engine's resolved view of a builder.</p>
 */
final class EngineConfiguration {

    private final Path directory;
    private final Duration leaseTimeout;
    private final Duration writerTimeout;
    private final DurabilityProfile durabilityProfile;
    private final Map<AdapterId, TypeAdapter<?>> adapters;
    private final Map<TokenizerId, Tokenizer> tokenizers;
    private final ModuleOpeningPolicy moduleOpening;
    private final IntegrityConfig integrity;
    private final IntegrityMode integrityMode;
    private final SigningKeyProvider signer;
    private final VerificationKeyProvider verifier;
    private final List<SchemaDefinition> schemas;

    private EngineConfiguration(
            Path directory,
            Duration leaseTimeout,
            Duration writerTimeout,
            DurabilityProfile durabilityProfile,
            Map<AdapterId, TypeAdapter<?>> adapters,
            Map<TokenizerId, Tokenizer> tokenizers,
            ModuleOpeningPolicy moduleOpening,
            IntegrityConfig integrity,
            IntegrityMode integrityMode,
            SigningKeyProvider signer,
            VerificationKeyProvider verifier,
            List<SchemaDefinition> schemas) {
        this.directory = directory;
        this.leaseTimeout = leaseTimeout;
        this.writerTimeout = writerTimeout;
        this.durabilityProfile = durabilityProfile;
        this.adapters = adapters;
        this.tokenizers = tokenizers;
        this.moduleOpening = moduleOpening;
        this.integrity = integrity;
        this.integrityMode = integrityMode;
        this.signer = signer;
        this.verifier = verifier;
        this.schemas = schemas;
    }

    static EngineConfiguration from(DatabaseBuilder builder) {
        IntegrityConfig integrity = ApiInternals.integrity(builder);
        return new EngineConfiguration(
                ApiInternals.directory(builder),
                ApiInternals.leaseTimeout(builder),
                ApiInternals.writerTimeout(builder),
                ApiInternals.durabilityProfile(builder),
                ApiInternals.adapters(builder),
                ApiInternals.tokenizers(builder),
                ApiInternals.moduleOpening(builder),
                integrity,
                ApiInternals.integrityMode(integrity),
                ApiInternals.signer(integrity),
                ApiInternals.verifier(integrity),
                ApiInternals.schemaDefinitions(builder));
    }

    Path directory() {
        return directory;
    }

    Duration leaseTimeout() {
        return leaseTimeout;
    }

    Duration writerTimeout() {
        return writerTimeout;
    }

    DurabilityProfile durabilityProfile() {
        return durabilityProfile;
    }

    Map<AdapterId, TypeAdapter<?>> adapters() {
        return adapters;
    }

    Map<TokenizerId, Tokenizer> tokenizers() {
        return tokenizers;
    }

    ModuleOpeningPolicy moduleOpening() {
        return moduleOpening;
    }

    IntegrityConfig integrity() {
        return integrity;
    }

    IntegrityMode integrityMode() {
        return integrityMode;
    }

    SigningKeyProvider signer() {
        return signer;
    }

    VerificationKeyProvider verifier() {
        return verifier;
    }

    List<SchemaDefinition> schemas() {
        return schemas;
    }
}
