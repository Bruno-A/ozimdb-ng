package org.ozimdb.fixture;

import java.security.PrivateKey;
import java.security.PublicKey;
import java.time.Instant;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.internal.crypto.integrity.CheckpointSignaturePreimage;
import org.ozim.db.internal.crypto.integrity.Ed25519;
import org.ozim.db.internal.crypto.integrity.HashChain;
import org.ozim.db.internal.crypto.integrity.ManifestSignaturePreimage;
import org.ozim.db.internal.crypto.integrity.PublicKeyFingerprint;
import org.ozim.db.internal.crypto.integrity.SignatureEnvelope;
import java.nio.file.Files;
import org.ozim.db.internal.storage.publication.Checkpoint;
import org.ozim.db.internal.storage.publication.CheckpointLayout;
import org.ozim.db.internal.storage.publication.CheckpointPublication;
import org.ozim.db.internal.storage.publication.Manifest;
import org.ozim.db.internal.storage.publication.ManifestPublication;
import org.ozim.db.internal.storage.publication.PublicationException;
import org.ozim.db.internal.storage.publication.PublicationNames;
import org.ozim.db.internal.storage.seam.NioDurableStorage;
import org.ozim.db.test.support.fault.FaultEvent;
import org.ozim.db.test.support.fault.FaultPlan;
import org.ozim.db.test.support.fault.FaultRecorder;
import org.ozim.db.test.support.fault.InjectionMode;
import org.ozim.db.test.support.storage.DurableStorageFaultDriver;

/**
 * The checkpoint and Manifest envelope scenarios.
 *
 * <p>The fixture composes the genesis pair from the production storage codecs
 * and the production cryptography, prints the raw bytes, and reports decode
 * outcomes. Every expected value the acceptance tests assert is recomputed from
 * the storage contract or verified with the JDK, never copied from a second
 * implementation of the same computation.</p>
 */
final class PublicationScenarios {

    /** The fixed capture instant of the genesis checkpoint. */
    static final Instant CAPTURED_AT = Instant.ofEpochSecond(1_700_000_000L, 123_456_789);

    /** The fixed creation instant of the initial Manifest. */
    static final Instant CREATED_AT = Instant.ofEpochSecond(1_699_999_999L, 987_654_321);

    private static final String ED25519_SEED =
            "9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60";
    private static final String ED25519_PUBLIC =
            "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a";
    private static final KeyId KEY_ID = KeyId.of("test-key-1");

    private PublicationScenarios() {
    }

    static void envelopes() {
        none();
        hashChain();
        signed();
        decoding();
    }

    static void chunking() {
        java.util.List<byte[]> entries = java.util.List.of(
                new byte[] {0x11},
                new byte[] {0x22, 0x23},
                new byte[] {0x33, 0x34, 0x35},
                new byte[] {0x44, 0x45, 0x46, 0x47});
        var frames = org.ozim.db.internal.storage.publication.CheckpointContent.chunk(
                org.ozim.db.internal.storage.publication.CheckpointBlock.TYPE_OBJECT, entries, 26);
        LogFixture.print("chunk.count", frames.size());
        for (int index = 0; index < frames.size(); index++) {
            LogFixture.print("chunk." + index + ".hex", Segments.hex(
                    org.ozim.db.internal.storage.publication.CheckpointBlock.encode(frames.get(index))));
        }
        try {
            org.ozim.db.internal.storage.publication.CheckpointContent.chunk(
                    org.ozim.db.internal.storage.publication.CheckpointBlock.TYPE_OBJECT,
                    java.util.List.of(new byte[7]), 26);
            LogFixture.print("chunk.oversized", "accepted");
        } catch (PublicationException exception) {
            LogFixture.print("chunk.oversized", exception.failure());
        }
        var empty = org.ozim.db.internal.storage.publication.CheckpointContent.chunk(
                org.ozim.db.internal.storage.publication.CheckpointBlock.TYPE_INDEX_DEFINITION, java.util.List.of());
        LogFixture.print("chunk.empty.hex", Segments.hex(
                org.ozim.db.internal.storage.publication.CheckpointBlock.encode(empty.get(0))));
        byte[] zeroCount = new byte[] {1, 0, 0, 0, 0, 0, 0, 0};
        try {
            org.ozim.db.internal.schema.codec.SchemaValueCodec.decodeCheckpointSchemaPayload(zeroCount);
            LogFixture.print("chunk.zeroCount.schema", "accepted");
        } catch (org.ozim.db.internal.schema.codec.SchemaValueCodecException exception) {
            LogFixture.print("chunk.zeroCount.schema", exception.failure());
        }
        try {
            org.ozim.db.internal.schema.codec.SchemaValueCodec.decodeCheckpointObjectPayload(
                    zeroCount, java.util.Map.of());
            LogFixture.print("chunk.zeroCount.object", "accepted");
        } catch (org.ozim.db.internal.schema.codec.SchemaValueCodecException exception) {
            LogFixture.print("chunk.zeroCount.object", exception.failure());
        }
    }

    static void publication(java.nio.file.Path databaseDirectory) throws java.io.IOException {
        java.nio.file.Files.createDirectories(
                org.ozim.db.internal.storage.publication.CheckpointLayout.directory(databaseDirectory));
        Checkpoint checkpoint = Checkpoint.genesis(
                LogFixture.DATABASE_UUID, IntegrityMode.NONE, CAPTURED_AT, Checkpoint.unsigned());
        Manifest manifest = Manifest.initial(
                LogFixture.DATABASE_UUID,
                IntegrityMode.NONE,
                CREATED_AT,
                checkpoint,
                HashChain.noneHead(),
                Manifest.unsigned());
        org.ozim.db.test.support.storage.RecordingDurableStorage recorder =
                org.ozim.db.test.support.storage.RecordingDurableStorage.delegatingTo(
                        new org.ozim.db.internal.storage.seam.NioDurableStorage());

        java.nio.file.Path published = org.ozim.db.internal.storage.publication.CheckpointPublication.publish(
                databaseDirectory, checkpoint, recorder);
        LogFixture.print("checkpoint.kinds", LogFixture.kindNames(recorder));
        operations("checkpoint", databaseDirectory, recorder);

        recorder.reset();
        java.nio.file.Path manifestFile = org.ozim.db.internal.storage.publication.ManifestPublication.replace(
                databaseDirectory, manifest, recorder);
        LogFixture.print("manifest.kinds", LogFixture.kindNames(recorder));
        operations("manifest", databaseDirectory, recorder);

        LogFixture.print("checkpoint.name", published.getFileName().toString());
        LogFixture.print("manifest.name", manifestFile.getFileName().toString());
        LogFixture.print("checkpoint.hex", Segments.hex(java.nio.file.Files.readAllBytes(published)));
        LogFixture.print("manifest.hex", Segments.hex(java.nio.file.Files.readAllBytes(manifestFile)));
        LogFixture.print("directory.entries", entries(databaseDirectory));
        LogFixture.print(
                "checkpoints.entries",
                entries(org.ozim.db.internal.storage.publication.CheckpointLayout.directory(databaseDirectory)));

        org.ozim.db.test.support.storage.RecordingDurableStorage conflicting =
                org.ozim.db.test.support.storage.RecordingDurableStorage.delegatingTo(
                        new org.ozim.db.internal.storage.seam.NioDurableStorage());
        try {
            org.ozim.db.internal.storage.publication.CheckpointPublication.publish(
                    databaseDirectory, checkpoint, conflicting);
            LogFixture.print("republish.outcome", "published");
        } catch (PublicationException exception) {
            LogFixture.print("republish.outcome", exception.failure().name());
        }
        LogFixture.print("republish.kinds", LogFixture.kindNames(conflicting));
    }

    private static void operations(
            String prefix, java.nio.file.Path databaseDirectory, org.ozim.db.test.support.storage.RecordingDurableStorage recorder) {
        java.util.List<org.ozim.db.test.support.storage.RecordingDurableStorage.Operation> operations =
                recorder.operations();
        LogFixture.print(prefix + ".operations", operations.size());
        for (int index = 0; index < operations.size(); index++) {
            org.ozim.db.test.support.storage.RecordingDurableStorage.Operation operation =
                    operations.get(index);
            LogFixture.print(prefix + ".op." + index + ".kind", operation.kind());
            String relative = databaseDirectory.relativize(operation.artifact()).toString().replace('\\', '/');
            LogFixture.print(prefix + ".op." + index + ".artifact", relative.isEmpty() ? "." : relative);
            LogFixture.print(prefix + ".op." + index + ".offset", operation.offset());
        }
    }

    private static String entries(java.nio.file.Path directory) throws java.io.IOException {
        try (java.util.stream.Stream<java.nio.file.Path> stream = java.nio.file.Files.list(directory)) {
            return stream.map(path -> path.getFileName().toString()).sorted().reduce((left, right) -> left + "," + right)
                    .orElse("");
        }
    }

    private static void none() {
        Checkpoint checkpoint = Checkpoint.genesis(
                LogFixture.DATABASE_UUID, IntegrityMode.NONE, CAPTURED_AT, Checkpoint.unsigned());
        Manifest manifest = Manifest.initial(
                LogFixture.DATABASE_UUID,
                IntegrityMode.NONE,
                CREATED_AT,
                checkpoint,
                HashChain.noneHead(),
                Manifest.unsigned());
        report("none", checkpoint, manifest);
    }

    private static void hashChain() {
        byte[] chainHead = HashChain.genesis(LogFixture.DATABASE_UUID);
        Checkpoint checkpoint = Checkpoint.genesis(
                LogFixture.DATABASE_UUID, IntegrityMode.HASH_CHAIN, CAPTURED_AT, Checkpoint.unsigned());
        Manifest manifest = Manifest.initial(
                LogFixture.DATABASE_UUID,
                IntegrityMode.HASH_CHAIN,
                CREATED_AT,
                checkpoint,
                chainHead,
                Manifest.unsigned());
        LogFixture.print("hash.chainHead", Segments.hex(chainHead));
        report("hash", checkpoint, manifest);
    }

    private static void signed() {
        PrivateKey privateKey = Ed25519.privateKeyFromSeed(Segments.unhex(ED25519_SEED));
        PublicKey publicKey = Ed25519.publicKeyFromRaw(Segments.unhex(ED25519_PUBLIC));
        byte[] publicKeyEncoded = publicKey.getEncoded();
        byte[] fingerprint = PublicKeyFingerprint.of(
                PublicKeyFingerprint.ALGORITHM_ID_ED25519, Ed25519.rawPublicKey(publicKey));
        Checkpoint.Signer checkpointSigner = prefix -> SignatureEnvelope.of(
                        KEY_ID,
                        fingerprint,
                        Ed25519.sign(privateKey, CheckpointSignaturePreimage.build(prefix, KEY_ID, fingerprint)))
                .encode();
        Manifest.Signer manifestSigner = prefix -> SignatureEnvelope.of(
                        KEY_ID,
                        fingerprint,
                        Ed25519.sign(privateKey, ManifestSignaturePreimage.build(prefix, KEY_ID, fingerprint)))
                .encode();
        Checkpoint checkpoint = Checkpoint.genesis(
                LogFixture.DATABASE_UUID, IntegrityMode.SIGNED_HASH_CHAIN, CAPTURED_AT, checkpointSigner);
        Manifest manifest = Manifest.initial(
                LogFixture.DATABASE_UUID,
                IntegrityMode.SIGNED_HASH_CHAIN,
                CREATED_AT,
                checkpoint,
                HashChain.genesis(LogFixture.DATABASE_UUID),
                manifestSigner);
        LogFixture.print("signed.publicKey", Segments.hex(publicKeyEncoded));
        LogFixture.print("signed.publicKeyRaw", Segments.hex(Ed25519.rawPublicKey(publicKey)));
        LogFixture.print("signed.fingerprint", Segments.hex(fingerprint));
        report("signed", checkpoint, manifest);
    }

    private static void decoding() {
        Checkpoint checkpoint = Checkpoint.genesis(
                LogFixture.DATABASE_UUID, IntegrityMode.NONE, CAPTURED_AT, Checkpoint.unsigned());
        Manifest manifest = Manifest.initial(
                LogFixture.DATABASE_UUID,
                IntegrityMode.NONE,
                CREATED_AT,
                checkpoint,
                HashChain.noneHead(),
                Manifest.unsigned());
        byte[] checkpointBytes = checkpoint.encoded();
        byte[] manifestBytes = manifest.encoded();

        reportDecode("decode.checkpoint.roundTrip", () -> Checkpoint.decode(checkpointBytes));
        reportDecode("decode.manifest.roundTrip", () -> Manifest.decode(manifestBytes));
        LogFixture.print("decode.manifest.binds", binds(manifest, checkpoint));

        reportDecode("decode.checkpoint.truncated", () -> Checkpoint.decode(
                Segments.slice(checkpointBytes, 0, Checkpoint.HEADER_LENGTH + 1)));
        byte[] wrongVersion = checkpointBytes.clone();
        wrongVersion[8] = 0x02;
        Segments.setU32(
                wrongVersion, Checkpoint.HEADER_LENGTH - 4, Segments.crc(wrongVersion, 0, Checkpoint.HEADER_LENGTH - 4));
        reportDecode("decode.checkpoint.version", () -> Checkpoint.decode(wrongVersion));
        byte[] wrongHeaderCrc = checkpointBytes.clone();
        wrongHeaderCrc[Checkpoint.HEADER_LENGTH - 1] ^= 0x01;
        reportDecode("decode.checkpoint.headerCrc", () -> Checkpoint.decode(wrongHeaderCrc));
        byte[] wrongContent = checkpointBytes.clone();
        wrongContent[Checkpoint.HEADER_LENGTH] ^= 0x01;
        reportDecode("decode.checkpoint.content", () -> Checkpoint.decode(wrongContent));
        byte[] wrongDigest = checkpointBytes.clone();
        wrongDigest[Checkpoint.HEADER_LENGTH + 36] ^= 0x01;
        reportDecode("decode.checkpoint.digest", () -> Checkpoint.decode(wrongDigest));
        byte[] wrongHighWater = checkpointBytes.clone();
        Segments.setU64(wrongHighWater, 40, 5);
        Segments.setU32(wrongHighWater, Checkpoint.HEADER_LENGTH - 4, Segments.crc(wrongHighWater, 0, 108));
        reportDecode("decode.checkpoint.highWater", () -> Checkpoint.decode(wrongHighWater));
        reportDecode("decode.checkpoint.trailing", () -> Checkpoint.decode(
                Segments.concat(checkpointBytes, new byte[] {0x00})));
        reportDecode("decode.checkpoint.signatureLength", () -> {
            byte[] bytes = checkpointBytes.clone();
            int signatureLengthOffset = checkpointBytes.length - 4;
            Segments.setU32(bytes, signatureLengthOffset, 1);
            return Checkpoint.decode(bytes);
        });

        byte[] wrongManifestVersion = manifestBytes.clone();
        wrongManifestVersion[8] = 0x02;
        Segments.setU32(
                wrongManifestVersion,
                Manifest.SIGNED_PREFIX_LENGTH,
                Segments.crc(wrongManifestVersion, 0, Manifest.SIGNED_PREFIX_LENGTH));
        reportDecode("decode.manifest.version", () -> Manifest.decode(wrongManifestVersion));
        byte[] wrongManifestCrc = manifestBytes.clone();
        wrongManifestCrc[Manifest.SIGNED_PREFIX_LENGTH] ^= 0x01;
        reportDecode("decode.manifest.headerCrc", () -> Manifest.decode(wrongManifestCrc));

        Checkpoint otherCheckpoint = Checkpoint.genesis(
                LogFixture.DATABASE_UUID,
                IntegrityMode.NONE,
                CAPTURED_AT.plusSeconds(1),
                Checkpoint.unsigned());
        LogFixture.print("decode.manifest.bindingMismatch", binds(manifest, otherCheckpoint));

        reportEncode("encode.checkpoint.signedUnsigned", () -> Checkpoint.genesis(
                LogFixture.DATABASE_UUID, IntegrityMode.SIGNED_HASH_CHAIN, CAPTURED_AT, Checkpoint.unsigned()));
        reportEncode("encode.manifest.signedUnsigned", () -> {
            Checkpoint signedCheckpoint = Checkpoint.genesis(
                    LogFixture.DATABASE_UUID,
                    IntegrityMode.SIGNED_HASH_CHAIN,
                    CAPTURED_AT,
                    prefix -> new byte[1]);
            return Manifest.initial(
                    LogFixture.DATABASE_UUID,
                    IntegrityMode.SIGNED_HASH_CHAIN,
                    CREATED_AT,
                    signedCheckpoint,
                    HashChain.genesis(LogFixture.DATABASE_UUID),
                    Manifest.unsigned());
        });
        byte[] nonZeroChainHead = new byte[32];
        nonZeroChainHead[0] = 0x01;
        reportEncode("encode.manifest.noneChainHead", () -> Manifest.initial(
                LogFixture.DATABASE_UUID,
                IntegrityMode.NONE,
                CREATED_AT,
                checkpoint,
                nonZeroChainHead,
                Manifest.unsigned()));
    }

    private static void report(String prefix, Checkpoint checkpoint, Manifest manifest) {
        LogFixture.print(prefix + ".checkpoint.length", checkpoint.encodedLength());
        LogFixture.print(prefix + ".checkpoint.hex", Segments.hex(checkpoint.encoded()));
        LogFixture.print(prefix + ".manifest.length", manifest.encodedLength());
        LogFixture.print(prefix + ".manifest.hex", Segments.hex(manifest.encoded()));
    }

    private static String binds(Manifest manifest, Checkpoint checkpoint) {
        try {
            manifest.requireBinds(checkpoint);
            return "bound";
        } catch (PublicationException exception) {
            return exception.failure().name();
        }
    }

    private static void reportDecode(String key, java.util.function.Supplier<Object> action) {
        try {
            action.get();
            LogFixture.print(key, "ok");
        } catch (PublicationException exception) {
            LogFixture.print(key, exception.failure().name());
        }
    }

    private static void reportEncode(String key, java.util.function.Supplier<Object> action) {
        try {
            action.get();
            LogFixture.print(key, "accepted");
        } catch (PublicationException exception) {
            LogFixture.print(key, exception.failure().name());
        }
    }

    static void faults(java.nio.file.Path root) throws java.io.IOException {
        Case[] cases = {
            new Case("write-before", FaultEvent.BEFORE_WRITE, InjectionMode.BEFORE),
            new Case("write-after", FaultEvent.AFTER_FULL_WRITE, InjectionMode.AFTER),
            new Case("force-before", FaultEvent.BEFORE_FORCE, InjectionMode.BEFORE),
            new Case("move-before", FaultEvent.BEFORE_ATOMIC_MOVE, InjectionMode.BEFORE),
            new Case("move-after", FaultEvent.AFTER_ATOMIC_MOVE, InjectionMode.AFTER),
            new Case("sync-before", FaultEvent.BEFORE_DIRECTORY_SYNC, InjectionMode.BEFORE),
        };
        for (Case fault : cases) {
            checkpointStage(root.resolve("checkpoint-" + fault.name()), fault);
        }
        for (Case fault : cases) {
            manifestStage(root.resolve("manifest-" + fault.name()), fault);
        }
        replaceStage(root.resolve("replace"));
    }

    private static void checkpointStage(java.nio.file.Path directory, Case fault) throws java.io.IOException {
        Files.createDirectories(CheckpointLayout.directory(directory));
        Checkpoint checkpoint = genesisCheckpoint();
        DurableStorageFaultDriver driver = faultDriver(fault);
        String prefix = "case.checkpoint." + fault.name() + ".";
        String outcome = "ok";
        try {
            CheckpointPublication.publish(directory, checkpoint, driver);
        } catch (PublicationException exception) {
            outcome = exception.failure().name();
        }
        java.nio.file.Path published = CheckpointLayout.fileFor(CheckpointLayout.directory(directory), 1);
        LogFixture.print(prefix + "outcome", outcome);
        LogFixture.print(prefix + "checkpoint", Files.exists(published) ? "present" : "absent");
        LogFixture.print(prefix + "temps", temporaryCount(directory, CheckpointLayout.directory(directory)));
        if (Files.exists(published)) {
            LogFixture.print(prefix + "hex", Segments.hex(Files.readAllBytes(published)));
        }
    }

    private static void manifestStage(java.nio.file.Path directory, Case fault) throws java.io.IOException {
        Files.createDirectories(CheckpointLayout.directory(directory));
        Checkpoint checkpoint = genesisCheckpoint();
        CheckpointPublication.publish(directory, checkpoint, new NioDurableStorage());
        Manifest manifest = genesisManifest(checkpoint);
        DurableStorageFaultDriver driver = faultDriver(fault);
        String prefix = "case.manifest." + fault.name() + ".";
        String outcome = "ok";
        try {
            ManifestPublication.replace(directory, manifest, driver);
        } catch (PublicationException exception) {
            outcome = exception.failure().name();
        }
        java.nio.file.Path published = directory.resolve(PublicationNames.MANIFEST);
        LogFixture.print(prefix + "outcome", outcome);
        LogFixture.print(prefix + "manifest", Files.exists(published) ? "present" : "absent");
        LogFixture.print(prefix + "temps", temporaryCount(directory, CheckpointLayout.directory(directory)));
        if (Files.exists(published)) {
            LogFixture.print(prefix + "hex", Segments.hex(Files.readAllBytes(published)));
        }
    }

    private static void replaceStage(java.nio.file.Path directory) throws java.io.IOException {
        Files.createDirectories(CheckpointLayout.directory(directory));
        Checkpoint checkpoint = genesisCheckpoint();
        CheckpointPublication.publish(directory, checkpoint, new NioDurableStorage());
        Manifest first = genesisManifest(checkpoint);
        ManifestPublication.replace(directory, first, new NioDurableStorage());
        byte[] original = Files.readAllBytes(directory.resolve(PublicationNames.MANIFEST));
        Manifest second = Manifest.initial(
                LogFixture.DATABASE_UUID,
                IntegrityMode.NONE,
                CREATED_AT.plusSeconds(1),
                checkpoint,
                HashChain.noneHead(),
                Manifest.unsigned());
        DurableStorageFaultDriver driver = faultDriver(
                new Case("replace", FaultEvent.BEFORE_ATOMIC_MOVE, InjectionMode.BEFORE));
        String outcome = "ok";
        try {
            ManifestPublication.replace(directory, second, driver);
        } catch (PublicationException exception) {
            outcome = exception.failure().name();
        }
        byte[] current = Files.readAllBytes(directory.resolve(PublicationNames.MANIFEST));
        LogFixture.print("case.replace.outcome", outcome);
        LogFixture.print("case.replace.manifest",
                java.util.Arrays.equals(original, current) ? "unchanged" : "changed");
    }

    private static Checkpoint genesisCheckpoint() {
        return Checkpoint.genesis(LogFixture.DATABASE_UUID, IntegrityMode.NONE, CAPTURED_AT, Checkpoint.unsigned());
    }

    private static Manifest genesisManifest(Checkpoint checkpoint) {
        return Manifest.initial(
                LogFixture.DATABASE_UUID,
                IntegrityMode.NONE,
                CREATED_AT,
                checkpoint,
                HashChain.noneHead(),
                Manifest.unsigned());
    }

    private static DurableStorageFaultDriver faultDriver(Case fault) {
        return new DurableStorageFaultDriver(
                new NioDurableStorage(),
                FaultPlan.at(fault.event(), fault.mode()),
                new FaultRecorder());
    }

    private static int temporaryCount(java.nio.file.Path directory, java.nio.file.Path checkpoints)
            throws java.io.IOException {
        int count = 0;
        for (java.nio.file.Path path : new java.nio.file.Path[] {directory, checkpoints}) {
            if (!Files.isDirectory(path)) {
                continue;
            }
            try (java.util.stream.Stream<java.nio.file.Path> entries = Files.list(path)) {
                count += (int) entries
                        .filter(entry -> PublicationNames.isTemporary(entry.getFileName().toString()))
                        .count();
            }
        }
        return count;
    }

    private record Case(String name, FaultEvent event, InjectionMode mode) {
    }
}
