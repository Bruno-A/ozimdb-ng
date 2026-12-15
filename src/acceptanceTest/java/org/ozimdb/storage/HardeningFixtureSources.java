package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the integrated-hardening engine fixture of ticket 27.
 *
 * <p>The fixture is a plain class-path consumer of the public API. It runs one
 * hostile workload per Integrity Mode and prints the contract-level
 * observations (error codes, visible counts, catalog sizes, round-trip facts)
 * its acceptance suite pins.</p>
 */
final class HardeningFixtureSources {

    private HardeningFixtureSources() {
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.hardening;

                import java.lang.reflect.Field;
                import java.nio.file.Path;
                import java.security.KeyPair;
                import java.time.Duration;
                import java.util.ArrayList;
                import java.util.Arrays;
                import java.util.HashMap;
                import java.util.List;
                import java.util.Map;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.DatabaseBuilder;
                import org.ozim.db.api.Oid;
                import org.ozim.db.api.ReadTransaction;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.adapter.AdapterId;
                import org.ozim.db.api.adapter.TypeAdapter;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.index.IndexDefinition;
                import org.ozim.db.api.integrity.IntegrityConfig;
                import org.ozim.db.api.integrity.IntegrityMode;
                import org.ozim.db.api.integrity.KeyId;
                import org.ozim.db.api.integrity.SigningKey;
                import org.ozim.db.api.integrity.VerificationKey;
                import org.ozim.db.api.query.FieldRef;
                import org.ozim.db.api.schema.IRValue;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.api.schema.SchemaType;
                import org.ozimdb.test.key.FixtureSigningKey;

                public final class HardeningMain {

                    private static Path directory;
                    private static IntegrityMode mode = IntegrityMode.NONE;
                    private static KeyPair keyPair;

                    private HardeningMain() {
                    }

                    public record Person(String name, Integer age) {
                    }

                    public record Note(String text) {
                    }

                    public record Blob(String text, byte[] data, List<String> tags) {
                    }

                    public static final class GuardedStringAdapter implements TypeAdapter<String> {
                        @Override public AdapterId id() { return AdapterId.of("guarded-string"); }
                        @Override public int version() { return 1; }
                        @Override public IRValue encode(String value) {
                            if ("boom".equals(value)) {
                                throw new IllegalStateException("boom");
                            }
                            return new IRValue.StringValue(value);
                        }
                        @Override public String decode(IRValue value) {
                            return ((IRValue.StringValue) value).value();
                        }
                        @Override public SchemaType schemaType() { return SchemaType.SimpleType.STRING; }
                    }

                    public static void main(String[] args) throws Exception {
                        directory = Path.of(args[0]);
                        Map<String, String> options = new HashMap<>();
                        for (int index = 1; index < args.length; index++) {
                            int equals = args[index].indexOf('=');
                            if (equals > 0) {
                                options.put(args[index].substring(0, equals), args[index].substring(equals + 1));
                            }
                        }
                        mode = IntegrityMode.valueOf(options.getOrDefault("mode", "NONE"));
                        print("mode.name", mode.name());
                        if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                            keyPair = FixtureSigningKey.pair();
                        }
                        integrated();
                        print("scenario.ok", "true");
                    }

                    private static void integrated() {
                        String text = "a".repeat(1_000_000);
                        byte[] data = new byte[1_000_000];
                        for (int index = 0; index < data.length; index++) {
                            data[index] = (byte) (index % 251);
                        }
                        List<String> tags = new ArrayList<>();
                        for (int index = 0; index < 10_000; index++) {
                            tags.add("t" + index);
                        }
                        try (Database database = open()) {
                            // A schema batch rejected for one declaration registers nothing.
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                print("schemaBatch.code", codeOf(
                                        () -> tx.schemas().register(personDefinition(), finalsDefinition())));
                                tx.rollback();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("schemaBatch.queryUnregistered",
                                        codeOf(() -> read.query(Person.class).list()));
                            }

                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition(), noteDefinition());
                                tx.persist(new Person("ada", 30));
                                tx.persist(new Person("grace", null));
                                tx.persist(new Person("alan", 41));
                                tx.commit();
                            }

                            // An adapter refusal rolls back the complete overlay, and the
                            // aborted provisional OID is allocated again afterwards.
                            Oid good;
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                good = tx.persist(new Note("ok"));
                                print("adapter.code", codeOf(() -> tx.persist(new Note("boom"))));
                                tx.rollback();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("adapter.visibleAfterRollback", read.query(Note.class).list().size());
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                Oid again = tx.persist(new Note("ok"));
                                print("adapter.oidReused", again.equals(good));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                List<Note> notes = read.query(Note.class).list();
                                print("adapter.visibleAfterGood", notes.size());
                                print("adapter.text", notes.isEmpty() ? "absent" : notes.get(0).text());
                            }

                            // A rejected then aborted index change leaves the catalog alone.
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                print("index.badCode", codeOf(() -> {
                                    tx.indexes().define(IndexDefinition.builder(Person.class)
                                            .singleField(Person::name).build());
                                    tx.indexes().define(IndexDefinition.builder(Person.class)
                                            .composite(Person::name, Person::name).build());
                                }));
                                tx.rollback();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("index.catalogAfterRollback", read.indexes().all().size());
                                print("index.scanResult", read.query(Person.class)
                                        .where(FieldRef.field(Person::name).eq("ada")).list().size());
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.indexes().define(IndexDefinition.builder(Person.class)
                                        .singleField(Person::name).build());
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("index.catalogAfterCommit", read.indexes().all().size());
                                print("index.indexedResult", read.query(Person.class)
                                        .where(FieldRef.field(Person::name).eq("ada")).list().size());
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.indexes().define(IndexDefinition.builder(Person.class)
                                        .singleField(Person::age).build());
                                tx.rollback();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("index.catalogAfterAbort", read.indexes().all().size());
                                print("limit.offsetMax", read.query(Person.class)
                                        .offset(Integer.MAX_VALUE).list().size());
                                print("limit.limitMax", read.query(Person.class)
                                        .limit(Integer.MAX_VALUE).list().size());
                                print("limit.limitZero", read.query(Person.class).limit(0).list().size());
                                print("limit.offsetNegative",
                                        codeOf(() -> read.query(Person.class).offset(-1)));
                                print("limit.limitNegative",
                                        codeOf(() -> read.query(Person.class).limit(-1)));
                            }

                            // A million-scale payload commits as one ordinary object.
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(blobDefinition());
                                tx.persist(new Blob(text, data, tags));
                                tx.commit();
                            }
                        }
                        // Runtime bindings are supplied per handle: the reopened
                        // database is opened with its definitions as startup schemas.
                        try (Database database = openBound()) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                List<Blob> rows = read.query(Blob.class).list();
                                print("large.rows", rows.size());
                                if (!rows.isEmpty()) {
                                    Blob blob = rows.get(0);
                                    print("large.textLength", blob.text().length());
                                    print("large.dataLength", blob.data().length);
                                    print("large.tagsSize", blob.tags().size());
                                    print("large.roundtrip", blob.text().equals(text)
                                            && Arrays.equals(blob.data(), data)
                                            && blob.tags().equals(tags));
                                }
                                print("reopen.persons", read.query(Person.class).list().size());
                                print("reopen.notes", read.query(Note.class).list().size());
                                print("reopen.indexes", read.indexes().all().size());
                                print("reopen.blobRows", rows.size());
                            }
                        }
                    }

                    private static Database open() {
                        DatabaseBuilder builder = Database.builder(directory)
                                .writerTimeout(Duration.ofSeconds(30));
                        if (mode != IntegrityMode.NONE) {
                            IntegrityConfig.Builder integrity = IntegrityConfig.builder().mode(mode);
                            if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                                KeyId keyId = KeyId.of("hardening-key");
                                SigningKey signing = new SigningKey(
                                        keyId, keyPair.getPrivate(), keyPair.getPublic());
                                VerificationKey verification = new VerificationKey(keyId, keyPair.getPublic());
                                integrity = integrity.signer(() -> signing).verifier(() -> List.of(verification));
                            }
                            builder = builder.integrity(integrity.build());
                        }
                        return builder.open();
                    }

                    private static Database openBound() {
                        DatabaseBuilder builder = Database.builder(directory)
                                .writerTimeout(Duration.ofSeconds(30))
                                .schema(personDefinition()).schema(noteDefinition()).schema(blobDefinition());
                        if (mode != IntegrityMode.NONE) {
                            IntegrityConfig.Builder integrity = IntegrityConfig.builder().mode(mode);
                            if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                                KeyId keyId = KeyId.of("hardening-key");
                                SigningKey signing = new SigningKey(
                                        keyId, keyPair.getPrivate(), keyPair.getPublic());
                                VerificationKey verification = new VerificationKey(keyId, keyPair.getPublic());
                                integrity = integrity.signer(() -> signing).verifier(() -> List.of(verification));
                            }
                            builder = builder.integrity(integrity.build());
                        }
                        return builder.open();
                    }

                    private static SchemaDefinition personDefinition() {
                        return SchemaDefinition.builder(Person.class)
                                .field(field(Person.class, "name"), Person::name)
                                .field(field(Person.class, "age"), Person::age)
                                .build();
                    }

                    private static SchemaDefinition noteDefinition() {
                        return SchemaDefinition.builder(Note.class)
                                .field(field(Note.class, "text"), Note::text)
                                .adapter(Note::text, new GuardedStringAdapter())
                                .build();
                    }

                    private static SchemaDefinition finalsDefinition() {
                        return SchemaDefinition.builder(Finals.class)
                                .field(field(Finals.class, "first"), Finals::getFirst)
                                .field(field(Finals.class, "second"), Finals::getSecond)
                                .field(field(Finals.class, "mutable"), Finals::getMutable)
                                .build();
                    }

                    private static SchemaDefinition blobDefinition() {
                        return SchemaDefinition.builder(Blob.class)
                                .field(field(Blob.class, "text"), Blob::text)
                                .field(field(Blob.class, "data"), Blob::data)
                                .field(field(Blob.class, "tags"), Blob::tags)
                                .build();
                    }

                    private static Field field(Class<?> owner, String name) {
                        try {
                            return owner.getDeclaredField(name);
                        } catch (NoSuchFieldException exception) {
                            throw new IllegalStateException("Missing fixture field " + name, exception);
                        }
                    }

                    private static String codeOf(Runnable action) {
                        try {
                            action.run();
                            return "none";
                        } catch (OzimdbException failure) {
                            return failure.code().name();
                        } catch (RuntimeException failure) {
                            return failure.getClass().getSimpleName();
                        }
                    }

                    private static void print(String key, Object value) {
                        System.out.println(key + "=" + value);
                    }
                }
                """;
    }

    static String finalsClass() {
        return """
                package org.ozimdb.test.hardening;

                public final class Finals {

                    private final String first;
                    private final int second;
                    private String mutable;

                    public Finals() {
                        first = "";
                        second = 0;
                    }

                    public String getFirst() {
                        return first;
                    }

                    public int getSecond() {
                        return second;
                    }

                    public String getMutable() {
                        return mutable;
                    }

                    public void setMutable(String mutable) {
                        this.mutable = mutable;
                    }
                }
                """;
    }

    static Map<String, String> sources() {
        return Map.of(
                SigningKeySource.FILE, SigningKeySource.content(),
                "org/ozimdb/test/hardening/Finals.java", finalsClass(),
                "org/ozimdb/test/hardening/HardeningMain.java", mainClass());
    }
}
