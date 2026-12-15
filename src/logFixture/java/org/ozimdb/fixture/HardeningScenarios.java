package org.ozimdb.fixture;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Supplier;
import org.ozim.db.api.Oid;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.index.IndexId;
import org.ozim.db.api.index.IndexKind;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaType;
import org.ozim.db.internal.crypto.integrity.CheckpointSignaturePreimage;
import org.ozim.db.internal.crypto.integrity.HashChain;
import org.ozim.db.internal.crypto.integrity.ManifestSignaturePreimage;
import org.ozim.db.internal.crypto.integrity.SignatureEnvelope;
import org.ozim.db.internal.schema.codec.DecodedObject;
import org.ozim.db.internal.schema.codec.DecodedSchemaDefine;
import org.ozim.db.internal.schema.codec.SchemaValueCodec;
import org.ozim.db.internal.schema.codec.SchemaValueCodecException;
import org.ozim.db.internal.storage.log.LogScan;
import org.ozim.db.internal.storage.log.LogTransaction;
import org.ozim.db.internal.storage.log.MutationLog;
import org.ozim.db.internal.storage.log.MutationLogConfig;
import org.ozim.db.internal.storage.log.MutationLogException;
import org.ozim.db.internal.storage.log.MutationRecord;
import org.ozim.db.internal.storage.log.SegmentLayout;
import org.ozim.db.internal.storage.publication.Checkpoint;
import org.ozim.db.internal.storage.publication.Manifest;
import org.ozim.db.internal.storage.publication.PublicationException;
import org.ozim.db.internal.storage.seam.NioDurableStorage;

/**
 * The ticket-27 hardening scenarios: deterministic fuzz plus named hostile
 * resource cases.
 *
 * <p>Fuzz mutates valid encoded artifacts byte by byte (flips, sets,
 * truncations, appends) and with a fixed-seed random walk. The only outcomes
 * the contract allows are a complete decode whose re-encoding is byte-identical
 * to the accepted input, or the typed codec/publication/log failure; an
 * unchecked exception, a mismatched re-encoding, a scan that invents commits,
 * or a read-only scan that modifies its segment is reported as a count the
 * acceptance suite pins at zero. The seeded walk runs twice and its outcome
 * digest must repeat, so the evidence is byte-for-byte reproducible.</p>
 */
final class HardeningScenarios {

    private static final long SEED = 27L;
    private static final int HOSTILE_COUNT = 0xFFFFFFFF;

    private HardeningScenarios() {
    }

    static void run(Path directory, IntegrityMode mode) throws Exception {
        ValueStats first = runValueFuzz();
        ValueStats second = runValueFuzz();
        printStats("fuzz.value", first);
        LogFixture.print("fuzz.deterministic", first.digest.equals(second.digest));
        printStats("fuzz.type", runTypeFuzz());
        printStats("fuzz.payload", runPayloadFuzz());
        publicationFuzz(mode);
        hostileConfig(directory, mode);
        hostile();
        logFuzz(directory, mode);
    }

    // ---------- value fuzz ----------

    private record ValueSeed(byte[] bytes, SchemaType expectedType) {
    }

    private record ValueStats(int cases, int accepted, int rejected, int unchecked, int mismatch,
            String uncheckedExample, String digest) {
    }

    private static List<ValueSeed> valueSeeds() {
        List<ValueSeed> seeds = new ArrayList<>();
        seeds.add(new ValueSeed(encode(new IRValue.StringValue("hello-hardening")),
                SchemaType.SimpleType.STRING));
        seeds.add(new ValueSeed(encode(new IRValue.BytesValue(new byte[] {0, 1, 2, (byte) 0xFF})),
                SchemaType.SimpleType.BYTE_ARRAY));
        seeds.add(new ValueSeed(encode(new IRValue.EnumValue("GREEN")), SchemaType.SimpleType.ENUM));
        seeds.add(new ValueSeed(encode(new IRValue.DecimalValue(
                        IRValue.DecimalKind.BIG_DECIMAL, new BigDecimal("1234.5678"))),
                SchemaType.SimpleType.BIG_DECIMAL));
        seeds.add(new ValueSeed(encode(new IRValue.ArrayValue(List.of(
                        integral(IRValue.IntegralWidth.INT, 1),
                        integral(IRValue.IntegralWidth.INT, -2),
                        integral(IRValue.IntegralWidth.INT, 300)))),
                new SchemaType.ArrayType(SchemaType.PrimitiveType.INT)));
        seeds.add(new ValueSeed(encode(new IRValue.ListValue(List.of(
                        new IRValue.StringValue("a"), new IRValue.StringValue("bb")))),
                new SchemaType.ListType(SchemaType.SimpleType.STRING)));
        seeds.add(new ValueSeed(encode(new IRValue.SetValue(new LinkedHashSet<>(List.of(
                        integral(IRValue.IntegralWidth.INT, 2),
                        integral(IRValue.IntegralWidth.INT, 1))))),
                new SchemaType.SetType(SchemaType.PrimitiveType.INT)));
        Map<IRValue, IRValue> map = new LinkedHashMap<>();
        map.put(new IRValue.StringValue("b"), integral(IRValue.IntegralWidth.INT, 2));
        map.put(new IRValue.StringValue("a"), integral(IRValue.IntegralWidth.INT, 1));
        seeds.add(new ValueSeed(encode(new IRValue.MapValue(map)),
                new SchemaType.MapType(SchemaType.SimpleType.STRING, SchemaType.PrimitiveType.INT)));
        seeds.add(new ValueSeed(encode(new IRValue.TemporalValue(
                        IRValue.TemporalKind.INSTANT, Instant.ofEpochSecond(1_700_000_000L, 42))),
                SchemaType.SimpleType.INSTANT));
        seeds.add(new ValueSeed(encode(new IRValue.OpaqueValue(
                        AdapterId.of("example-tokens"), 3, new byte[] {(byte) 0xCA, (byte) 0xFE})),
                SchemaType.SimpleType.OPAQUE));
        return seeds;
    }

    private static byte[] encode(IRValue value) {
        return SchemaValueCodec.encodeValue(value);
    }

    private static ValueStats runValueFuzz() {
        int cases = 0;
        int accepted = 0;
        int rejected = 0;
        int unchecked = 0;
        int mismatch = 0;
        String example = "none";
        StringBuilder outcomes = new StringBuilder();
        for (ValueSeed seed : valueSeeds()) {
            for (byte[] mutated : mutations(seed.bytes())) {
                cases++;
                boolean decoded = false;
                try {
                    IRValue value = SchemaValueCodec.decodeValue(mutated, seed.expectedType());
                    decoded = true;
                    if (Arrays.equals(SchemaValueCodec.encodeValue(value), mutated)) {
                        accepted++;
                        outcomes.append("A;");
                    } else {
                        mismatch++;
                        outcomes.append("M;");
                    }
                } catch (SchemaValueCodecException failure) {
                    if (decoded) {
                        mismatch++;
                        outcomes.append("M;");
                    } else {
                        rejected++;
                        outcomes.append(failure.failure().name()).append(';');
                    }
                } catch (Throwable failure) {
                    unchecked++;
                    outcomes.append("U;");
                    if (example.equals("none")) {
                        example = failure.getClass().getSimpleName();
                    }
                }
            }
        }
        return new ValueStats(cases, accepted, rejected, unchecked, mismatch, example, digest(outcomes));
    }

    private static List<byte[]> mutations(byte[] valid) {
        List<byte[]> mutants = new ArrayList<>();
        for (int position = 0; position < valid.length; position++) {
            byte[] flipAll = valid.clone();
            flipAll[position] ^= (byte) 0xFF;
            mutants.add(flipAll);
            byte[] flipLow = valid.clone();
            flipLow[position] ^= 0x01;
            mutants.add(flipLow);
            byte[] zero = valid.clone();
            zero[position] = 0;
            mutants.add(zero);
            byte[] ones = valid.clone();
            ones[position] = (byte) 0xFF;
            mutants.add(ones);
        }
        for (int length = 0; length < valid.length; length++) {
            mutants.add(Arrays.copyOf(valid, length));
        }
        mutants.add(Arrays.copyOf(valid, valid.length + 1));
        byte[] appended = Arrays.copyOf(valid, valid.length + 1);
        appended[valid.length] = (byte) 0xFF;
        mutants.add(appended);
        Random random = new Random(SEED + valid.length);
        for (int iteration = 0; iteration < 60; iteration++) {
            byte[] mutant = valid.clone();
            int flips = 1 + random.nextInt(3);
            for (int flip = 0; flip < flips; flip++) {
                mutant[random.nextInt(mutant.length)] ^= (byte) (1 + random.nextInt(255));
            }
            mutants.add(mutant);
        }
        return mutants;
    }

    // ---------- schema type fuzz ----------

    private static ValueStats runTypeFuzz() {
        List<SchemaType> types = List.of(
                SchemaType.PrimitiveType.INT,
                SchemaType.SimpleType.STRING,
                new SchemaType.ArrayType(new SchemaType.ListType(
                        new SchemaType.OptionalType(SchemaType.BoxedType.INT))),
                new SchemaType.MapType(SchemaType.SimpleType.STRING,
                        new SchemaType.ArrayType(new SchemaType.ReferenceType(ClassId.of(42)))),
                new SchemaType.SetType(SchemaType.SimpleType.ENUM));
        int cases = 0;
        int accepted = 0;
        int rejected = 0;
        int unchecked = 0;
        int mismatch = 0;
        String example = "none";
        for (SchemaType type : types) {
            byte[] valid = SchemaValueCodec.encodeSchemaType(type);
            for (byte[] mutated : mutations(valid)) {
                cases++;
                boolean decoded = false;
                try {
                    SchemaType decodedType = SchemaValueCodec.decodeSchemaType(mutated);
                    decoded = true;
                    if (Arrays.equals(SchemaValueCodec.encodeSchemaType(decodedType), mutated)) {
                        accepted++;
                    } else {
                        mismatch++;
                    }
                } catch (SchemaValueCodecException failure) {
                    if (decoded) {
                        mismatch++;
                    } else {
                        rejected++;
                    }
                } catch (Throwable failure) {
                    unchecked++;
                    if (example.equals("none")) {
                        example = failure.getClass().getSimpleName();
                    }
                }
            }
        }
        return new ValueStats(cases, accepted, rejected, unchecked, mismatch, example, "");
    }

    // ---------- payload fuzz ----------

    private interface PayloadDecoder {
        byte[] decodeAndReEncode(byte[] payload);
    }

    private static ValueStats runPayloadFuzz() {
        SchemaDescriptor simple = simpleDescriptor();
        IRObject simpleObject = simpleObject();
        byte[] schemaDefine = new MutationRecord.SchemaDefine(
                        3, 1, SchemaValueCodec.encodeSchemaDefineBody(simple))
                .encode();
        byte[] objectPut = new MutationRecord.ObjectPut(
                        1, 3, 1, 2, SchemaValueCodec.encodeObjectPutBody(simpleObject, simple))
                .encode();
        IndexDescriptor index = new IndexDescriptor(IndexId.of(1), ClassId.of(3),
                IndexKind.SINGLE_FIELD, List.of(FieldId.of(7)), null);
        byte[] indexDefine = new MutationRecord.IndexDefine(
                        1, SchemaValueCodec.encodeIndexDefineBody(index))
                .encode();
        byte[] checkpointSchema = concat(prefix(),
                u32(1), SchemaValueCodec.encodeCheckpointDescriptor(simple));
        byte[] checkpointObject = concat(prefix(), u32(1),
                SchemaValueCodec.encodeCheckpointObject(Oid.of(1), simpleObject, simple));
        byte[] checkpointIndex = concat(prefix(), u32(1),
                SchemaValueCodec.encodeCheckpointIndexDefinition(index));
        Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors =
                Map.of(simple.classId(), Map.of(simple.schemaVersion(), simple));

        List<PayloadDecoder> decoders = List.of(
                payload -> {
                    DecodedSchemaDefine decoded = SchemaValueCodec.decodeSchemaDefinePayload(payload);
                    if (decoded.descriptor() == null) {
                        return payload;
                    }
                    return new MutationRecord.SchemaDefine(decoded.classId().value(),
                                    decoded.schemaVersion(),
                                    SchemaValueCodec.encodeSchemaDefineBody(decoded.descriptor(),
                                            decoded.binding(),
                                            decoded.migrationPaths().isEmpty()
                                                    ? null : decoded.migrationPaths()))
                            .encode();
                },
                payload -> {
                    DecodedObject decoded = SchemaValueCodec.decodeObjectPutPayload(payload, simple);
                    IRObject object = decoded.object();
                    return new MutationRecord.ObjectPut(decoded.oid().value(),
                                    object.classId().value(), object.schemaVersion(), object.fields().size(),
                                    SchemaValueCodec.encodeObjectPutBody(object, simple))
                            .encode();
                },
                payload -> {
                    IndexDescriptor decoded = SchemaValueCodec.decodeIndexDefinePayload(payload);
                    return new MutationRecord.IndexDefine(decoded.indexId().value(),
                                    SchemaValueCodec.encodeIndexDefineBody(decoded))
                            .encode();
                },
                payload -> {
                    SchemaValueCodec.decodeCheckpointSchemaPayload(payload);
                    return payload;
                },
                payload -> {
                    SchemaValueCodec.decodeCheckpointObjectPayload(payload, descriptors);
                    return payload;
                },
                payload -> {
                    SchemaValueCodec.decodeCheckpointIndexPayload(payload);
                    return payload;
                });
        List<byte[]> payloads = List.of(
                schemaDefine, objectPut, indexDefine, checkpointSchema, checkpointObject, checkpointIndex);

        int cases = 0;
        int accepted = 0;
        int rejected = 0;
        int unchecked = 0;
        int mismatch = 0;
        String example = "none";
        for (int payloadIndex = 0; payloadIndex < payloads.size(); payloadIndex++) {
            PayloadDecoder decoder = decoders.get(payloadIndex);
            for (byte[] mutated : mutations(payloads.get(payloadIndex))) {
                cases++;
                boolean decoded = false;
                try {
                    byte[] roundTrip = decoder.decodeAndReEncode(mutated);
                    decoded = true;
                    if (Arrays.equals(roundTrip, mutated)) {
                        accepted++;
                    } else {
                        mismatch++;
                    }
                } catch (SchemaValueCodecException failure) {
                    if (decoded) {
                        mismatch++;
                    } else {
                        rejected++;
                    }
                } catch (Throwable failure) {
                    unchecked++;
                    if (example.equals("none")) {
                        example = failure.getClass().getSimpleName();
                    }
                }
            }
        }
        return new ValueStats(cases, accepted, rejected, unchecked, mismatch, example, "");
    }

    // ---------- publication fuzz ----------

    private static void publicationFuzz(IntegrityMode mode) {
        GenesisPair genesis = new GenesisPair(mode);
        List<byte[]> artifacts = List.of(genesis.checkpointBytes(), genesis.manifestBytes());
        int cases = 0;
        int accepted = 0;
        int rejected = 0;
        int unchecked = 0;
        String example = "none";
        for (int index = 0; index < artifacts.size(); index++) {
            byte[] valid = artifacts.get(index);
            boolean checkpoint = index == 0;
            for (byte[] mutated : mutations(valid)) {
                cases++;
                try {
                    if (checkpoint) {
                        Checkpoint.decode(mutated);
                    } else {
                        Manifest.decode(mutated);
                    }
                    accepted++;
                } catch (PublicationException failure) {
                    rejected++;
                } catch (Throwable failure) {
                    unchecked++;
                    if (example.equals("none")) {
                        example = failure.getClass().getSimpleName();
                    }
                }
            }
        }
        LogFixture.print("fuzz.publication.cases", cases);
        LogFixture.print("fuzz.publication.accepted", accepted);
        LogFixture.print("fuzz.publication.rejected", rejected);
        LogFixture.print("fuzz.publication.unchecked", unchecked);
        LogFixture.print("fuzz.publication.uncheckedExample", example);
    }

    /** Builds the genesis pair for one mode, in the fixture's fixed key. */
    private static final class GenesisPair {
        private final byte[] checkpointBytes;
        private final byte[] manifestBytes;

        GenesisPair(IntegrityMode mode) {
            Checkpoint checkpoint = Checkpoint.genesis(LogFixture.DATABASE_UUID, mode,
                    PublicationScenarios.CAPTURED_AT, checkpointSigner(mode));
            Manifest manifest = Manifest.initial(LogFixture.DATABASE_UUID, mode,
                    PublicationScenarios.CREATED_AT, checkpoint, chainHead(mode), manifestSigner(mode));
            this.checkpointBytes = checkpoint.encoded();
            this.manifestBytes = manifest.encoded();
        }

        byte[] checkpointBytes() {
            return checkpointBytes;
        }

        byte[] manifestBytes() {
            return manifestBytes;
        }

        private static byte[] chainHead(IntegrityMode mode) {
            return mode == IntegrityMode.NONE
                    ? HashChain.noneHead()
                    : HashChain.genesis(LogFixture.DATABASE_UUID);
        }

        private static Checkpoint.Signer checkpointSigner(IntegrityMode mode) {
            if (mode != IntegrityMode.SIGNED_HASH_CHAIN) {
                return Checkpoint.unsigned();
            }
            FixtureKey key = FixtureKey.of();
            return prefix -> SignatureEnvelope.of(key.keyId(), key.fingerprint(),
                            key.sign(CheckpointSignaturePreimage.build(prefix, key.keyId(), key.fingerprint())))
                    .encode();
        }

        private static Manifest.Signer manifestSigner(IntegrityMode mode) {
            if (mode != IntegrityMode.SIGNED_HASH_CHAIN) {
                return Manifest.unsigned();
            }
            FixtureKey key = FixtureKey.of();
            return prefix -> SignatureEnvelope.of(key.keyId(), key.fingerprint(),
                            key.sign(ManifestSignaturePreimage.build(prefix, key.keyId(), key.fingerprint())))
                    .encode();
        }
    }

    // ---------- hostile named cases ----------

    private static void hostileConfig(Path directory, IntegrityMode mode) {
        LogFixture.print("hostile.config.frame-too-large", configFailure(directory, mode, Integer.MAX_VALUE));
        LogFixture.print("hostile.config.frame-too-small", configFailure(directory, mode, 10));
    }

    private static String configFailure(Path directory, IntegrityMode mode, int maxFrameLength) {
        try {
            MutationLogConfig.builder(SegmentLayout.directory(directory.resolve("config-case")),
                            LogFixture.DATABASE_UUID, mode, new NioDurableStorage())
                    .maxFrameLengthBytes(maxFrameLength)
                    .build();
            return "accepted";
        } catch (IllegalArgumentException failure) {
            return "IllegalArgumentException";
        }
    }

    private static void hostile() {
        // Container counts: a count the remaining bytes cannot hold must fail
        // as LENGTH_OUT_OF_RANGE before any allocation sized by it.
        valueReject("count.array-overflow", bytes(0x09, HOSTILE_COUNT),
                new SchemaType.ArrayType(SchemaType.PrimitiveType.INT));
        valueReject("count.list-overflow", bytes(0x0A, HOSTILE_COUNT),
                new SchemaType.ListType(SchemaType.SimpleType.STRING));
        valueReject("count.set-overflow", bytes(0x0B, HOSTILE_COUNT),
                new SchemaType.SetType(SchemaType.PrimitiveType.INT));
        valueReject("count.map-overflow", bytes(0x0C, HOSTILE_COUNT),
                new SchemaType.MapType(SchemaType.SimpleType.STRING, SchemaType.PrimitiveType.INT));
        valueReject("count.array-beyond",
                concat(bytes(0x09, 3), integralBytes(1), integralBytes(-2)),
                new SchemaType.ArrayType(SchemaType.PrimitiveType.INT));
        valueReject("count.list-beyond",
                concat(bytes(0x0A, 2), stringBytes("a")),
                new SchemaType.ListType(SchemaType.SimpleType.STRING));
        valueReject("count.set-beyond",
                concat(bytes(0x0B, 2), integralBytes(1)),
                new SchemaType.SetType(SchemaType.PrimitiveType.INT));
        valueReject("count.map-beyond",
                concat(bytes(0x0C, 2), stringBytes("a"), integralBytes(1)),
                new SchemaType.MapType(SchemaType.SimpleType.STRING, SchemaType.PrimitiveType.INT));

        // Lengths near the addressable ceiling.
        valueReject("length.string-overflow", bytes(0x05, HOSTILE_COUNT), SchemaType.SimpleType.STRING);
        valueReject("length.string-max", bytes(0x05, 0x7FFFFFFF), SchemaType.SimpleType.STRING);
        valueReject("length.string-beyond", concat(bytes(0x05, 5), new byte[] {'h'}),
                SchemaType.SimpleType.STRING);
        valueReject("length.bytes-overflow", bytes(0x08, HOSTILE_COUNT), SchemaType.SimpleType.BYTE_ARRAY);
        valueReject("length.enum-overflow", bytes(0x06, HOSTILE_COUNT), SchemaType.SimpleType.ENUM);
        valueReject("length.opaque-id-overflow", bytes(0x10, HOSTILE_COUNT), SchemaType.SimpleType.OPAQUE);
        valueReject("length.opaque-payload-overflow",
                concat(bytes(0x10, 1), new byte[] {'x'}, u32(1), u32(HOSTILE_COUNT)),
                SchemaType.SimpleType.OPAQUE);

        // Nesting at and beyond the hard limit of 256, per container kind.
        LogFixture.print("hostile.nesting.type256",
                typeOutcome(typeBytes(Kind.ARRAY, 256)));
        LogFixture.print("hostile.nesting.value256",
                valueOutcome(valueBytes(Kind.ARRAY, 256), typeChain(Kind.ARRAY, 256)));
        for (Kind kind : List.of(Kind.ARRAY, Kind.LIST, Kind.OPTIONAL, Kind.MAP_VALUE)) {
            String name = switch (kind) {
                case ARRAY -> "array";
                case LIST -> "list";
                case OPTIONAL -> "optional";
                case MAP_VALUE -> "map-value";
            };
            LogFixture.print("hostile.nesting.type257-" + name, typeOutcome(typeBytes(kind, 257)));
            LogFixture.print("hostile.nesting.value257-" + name,
                    valueOutcome(valueBytes(kind, 257), typeChain(kind, 257)));
        }
        LogFixture.print("hostile.nesting.encode-type257-list",
                failureOf(() -> SchemaValueCodec.encodeSchemaType(typeChain(Kind.LIST, 257))));
        LogFixture.print("hostile.nesting.encode-value257-optional",
                failureOf(() -> SchemaValueCodec.encodeValue(valueChain(Kind.OPTIONAL, 257))));

        // Payload counts in the framed block and record grammars.
        payloadReject("payload.checkpoint-schema-count", concat(prefix(), u32(HOSTILE_COUNT)),
                payload -> SchemaValueCodec.decodeCheckpointSchemaPayload(payload));
        payloadReject("payload.checkpoint-object-count", concat(prefix(), u32(HOSTILE_COUNT)),
                payload -> SchemaValueCodec.decodeCheckpointObjectPayload(payload, Map.of()));
        payloadReject("payload.checkpoint-index-count", concat(prefix(), u32(HOSTILE_COUNT)),
                payload -> SchemaValueCodec.decodeCheckpointIndexPayload(payload));
        IndexDescriptor index = new IndexDescriptor(IndexId.of(1), ClassId.of(3),
                IndexKind.SINGLE_FIELD, List.of(FieldId.of(7)), null);
        byte[] indexPayload = new MutationRecord.IndexDefine(
                        1, SchemaValueCodec.encodeIndexDefineBody(index))
                .encode();
        // PV1 (4) + Index ID (8) + Class ID (8) + kind (1) precedes the count.
        Segments.setU32(indexPayload, 21, HOSTILE_COUNT);
        payloadReject("payload.index-field-count", indexPayload,
                payload -> SchemaValueCodec.decodeIndexDefinePayload(payload));
    }

    private enum Kind {
        ARRAY, LIST, OPTIONAL, MAP_VALUE
    }

    private static SchemaType typeChain(Kind kind, int depth) {
        SchemaType type = SchemaType.PrimitiveType.INT;
        for (int index = 0; index < depth; index++) {
            type = switch (kind) {
                case ARRAY -> new SchemaType.ArrayType(type);
                case LIST -> new SchemaType.ListType(type);
                case OPTIONAL -> new SchemaType.OptionalType(type);
                case MAP_VALUE -> new SchemaType.MapType(SchemaType.SimpleType.STRING, type);
            };
        }
        return type;
    }

    private static byte[] typeBytes(Kind kind, int depth) {
        byte[] bytes = new byte[] {0x04};
        for (int index = 0; index < depth; index++) {
            bytes = switch (kind) {
                case ARRAY -> concat(new byte[] {0x50}, bytes);
                case LIST -> concat(new byte[] {0x51}, bytes);
                case OPTIONAL -> concat(new byte[] {0x53}, bytes);
                case MAP_VALUE -> concat(new byte[] {0x54, 0x21}, bytes);
            };
        }
        return bytes;
    }

    private static IRValue valueChain(Kind kind, int depth) {
        IRValue value = integral(IRValue.IntegralWidth.INT, 1);
        for (int index = 0; index < depth; index++) {
            value = switch (kind) {
                case ARRAY -> new IRValue.ArrayValue(List.of(value));
                case LIST -> new IRValue.ListValue(List.of(value));
                case OPTIONAL -> new IRValue.OptionalValue(value);
                case MAP_VALUE -> {
                    Map<IRValue, IRValue> entries = new LinkedHashMap<>();
                    entries.put(new IRValue.StringValue("k"), value);
                    yield new IRValue.MapValue(entries);
                }
            };
        }
        return value;
    }

    private static byte[] valueBytes(Kind kind, int depth) {
        byte[] bytes = integralBytes(1);
        for (int index = 0; index < depth; index++) {
            bytes = switch (kind) {
                case ARRAY -> concat(new byte[] {0x09, 0, 0, 0, 1}, bytes);
                case LIST -> concat(new byte[] {0x0A, 0, 0, 0, 1}, bytes);
                case OPTIONAL -> concat(new byte[] {0x0D}, bytes);
                case MAP_VALUE -> concat(
                        new byte[] {0x0C, 0, 0, 0, 1}, stringBytes("k"), bytes);
            };
        }
        return bytes;
    }

    private static String typeOutcome(byte[] bytes) {
        try {
            SchemaValueCodec.decodeSchemaType(bytes);
            return "ok";
        } catch (SchemaValueCodecException failure) {
            return failure.failure().name();
        }
    }

    private static String valueOutcome(byte[] bytes, SchemaType expectedType) {
        try {
            SchemaValueCodec.decodeValue(bytes, expectedType);
            return "ok";
        } catch (SchemaValueCodecException failure) {
            return failure.failure().name();
        }
    }

    private static void valueReject(String key, byte[] bytes, SchemaType expectedType) {
        LogFixture.print("hostile." + key, valueOutcome(bytes, expectedType));
    }

    private interface PayloadAction {
        void run(byte[] payload);
    }

    private static void payloadReject(String key, byte[] payload, PayloadAction action) {
        try {
            action.run(payload);
            LogFixture.print("hostile." + key, "accepted");
        } catch (SchemaValueCodecException failure) {
            LogFixture.print("hostile." + key, failure.failure().name());
        }
    }

    private static String failureOf(Supplier<byte[]> action) {
        try {
            action.get();
            return "accepted";
        } catch (SchemaValueCodecException failure) {
            return failure.failure().name();
        }
    }

    // ---------- log scan fuzz ----------

    private static void logFuzz(Path directory, IntegrityMode mode) throws Exception {
        Path seedDirectory = directory.resolve("log-seed");
        IntegrityContext context = IntegrityContext.of(mode);
        try (MutationLog log = LogFixture.open(seedDirectory, mode, new NioDurableStorage(), 4096)) {
            LogTransaction first = log.begin();
            first.append(LogFixture.put(1, (byte) 0x01));
            context.commit(first, 1_700_000_000L);
            LogTransaction second = log.begin();
            second.append(LogFixture.delete(2));
            context.commit(second, 1_700_000_001L);
        }
        List<Path> seedFiles = Segments.files(SegmentLayout.directory(seedDirectory));
        byte[] valid = Segments.read(seedFiles.get(0));
        String segmentName = seedFiles.get(0).getFileName().toString();

        int cases = 0;
        int ok = 0;
        int typed = 0;
        int unchecked = 0;
        int commitsOutOfRange = 0;
        int mutatedByInspect = 0;
        String example = "none";
        Random random = new Random(SEED);
        Path caseRoot = directory.resolve("log-cases");
        Files.createDirectories(caseRoot);
        for (int iteration = 0; iteration < 280; iteration++) {
            byte[] mutated = switch (iteration % 3) {
                case 0 -> Arrays.copyOf(valid, 56 + random.nextInt(valid.length - 55));
                case 1 -> {
                    byte[] flip = valid.clone();
                    int flips = 1 + random.nextInt(3);
                    for (int flipIndex = 0; flipIndex < flips; flipIndex++) {
                        flip[random.nextInt(flip.length)] ^= (byte) (1 + random.nextInt(255));
                    }
                    yield flip;
                }
                default -> {
                    byte[] appended = Arrays.copyOf(valid, valid.length + 1 + random.nextInt(20));
                    for (int index = valid.length; index < appended.length; index++) {
                        appended[index] = (byte) random.nextInt(256);
                    }
                    yield appended;
                }
            };
            cases++;
            Path caseDirectory = caseRoot.resolve("case-" + iteration);
            Path mutations = SegmentLayout.directory(caseDirectory);
            Files.createDirectories(mutations);
            Path segmentFile = mutations.resolve(segmentName);
            Files.write(segmentFile, mutated);
            MutationLogConfig config = MutationLogConfig.builder(mutations, LogFixture.DATABASE_UUID,
                            mode, new NioDurableStorage())
                    .segmentSizeBytes(4096)
                    .build();
            try {
                LogScan scan = MutationLog.inspect(config);
                ok++;
                if (scan.committedTransactionCount() > 2) {
                    commitsOutOfRange++;
                }
            } catch (MutationLogException failure) {
                typed++;
            } catch (Throwable failure) {
                unchecked++;
                if (example.equals("none")) {
                    example = failure.getClass().getSimpleName();
                }
            }
            if (!Arrays.equals(mutated, Files.readAllBytes(segmentFile))) {
                mutatedByInspect++;
            }
            deleteTree(caseDirectory);
        }
        LogFixture.print("fuzz.log.cases", cases);
        LogFixture.print("fuzz.log.ok", ok);
        LogFixture.print("fuzz.log.typed", typed);
        LogFixture.print("fuzz.log.unchecked", unchecked);
        LogFixture.print("fuzz.log.uncheckedExample", example);
        LogFixture.print("fuzz.log.commitsOutOfRange", commitsOutOfRange);
        LogFixture.print("fuzz.log.mutatedByInspect", mutatedByInspect);
    }

    private static void deleteTree(Path directory) throws IOException {
        if (!Files.exists(directory)) {
            return;
        }
        try (var paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    // ---------- shared helpers ----------

    private static void printStats(String prefix, ValueStats stats) {
        LogFixture.print(prefix + ".cases", stats.cases());
        LogFixture.print(prefix + ".accepted", stats.accepted());
        LogFixture.print(prefix + ".rejected", stats.rejected());
        LogFixture.print(prefix + ".unchecked", stats.unchecked());
        LogFixture.print(prefix + ".acceptedMismatch", stats.mismatch());
        LogFixture.print(prefix + ".uncheckedExample", stats.uncheckedExample());
    }

    private static String digest(StringBuilder outcomes) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(outcomes.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return Segments.hex(hash);
        } catch (NoSuchAlgorithmException failure) {
            throw new AssertionError(failure);
        }
    }

    private static IRValue integral(IRValue.IntegralWidth width, long value) {
        return new IRValue.IntegralValue(width, value);
    }

    private static SchemaDescriptor simpleDescriptor() {
        return new SchemaDescriptor(
                ClassId.of(3),
                1,
                null,
                null,
                List.of(
                        new FieldDescriptor(
                                FieldId.of(7), "name", SchemaType.SimpleType.STRING, null, 0, List.of()),
                        new FieldDescriptor(
                                FieldId.of(9), "active", SchemaType.PrimitiveType.BOOLEAN, null, 0,
                                List.of())));
    }

    private static IRObject simpleObject() {
        return new IRObject(
                ClassId.of(3),
                1,
                Map.of(
                        FieldId.of(7), new IRValue.StringValue("x"),
                        FieldId.of(9), new IRValue.BooleanValue(true)));
    }

    private static byte[] prefix() {
        return new byte[] {1, 0, 0, 0};
    }

    private static byte[] u32(long value) {
        return new byte[] {
            (byte) (value >>> 24), (byte) (value >>> 16), (byte) (value >>> 8), (byte) value};
    }

    private static byte[] bytes(int tag, long count) {
        return concat(new byte[] {(byte) tag}, u32(count));
    }

    private static byte[] integralBytes(int value) {
        return concat(new byte[] {0x02, 0x04}, u32(value & 0xFFFFFFFFL));
    }

    private static byte[] stringBytes(String value) {
        byte[] text = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return concat(new byte[] {0x05}, u32(text.length), text);
    }

    private static byte[] concat(byte[]... parts) {
        return Segments.concat(parts);
    }
}
