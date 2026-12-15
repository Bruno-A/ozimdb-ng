package org.ozimdb.storage;

import java.util.Map;

/**
 * Inline sources of the offline-history fixture (ticket 24).
 *
 * <p>One build scenario creates a quiescent database with a fixed timeline:
 * genesis, tx1 registers {@code Person} (101) and persists two people, a
 * checkpoint, tx2 registers {@code Link} (102) and {@code Holder} (103) with a
 * self-cycle and shared references, a checkpoint, tx3 defines three indexes,
 * tx4 registers {@code Counter} (104) at version 1 and persists one object, a
 * checkpoint, tx5 evolves the counter to version 2 with a migration path,
 * tx6 registers and persists the rich {@code Types} (105), record {@code Rec}
 * (106), constructor-sensitive {@code Boom} (107) and a standalone person, a
 * checkpoint, tx7 deletes the standalone person, and tx8 aborts. Every other
 * scenario opens the directory through {@code OfflineHistory} and prints the
 * properties the suites assert.</p>
 */
final class OfflineHistoryFixtureSources {

    private OfflineHistoryFixtureSources() {
    }

    static String mainClass() {
        return "org.ozimdb.test.offline.OfflineMain";
    }

    static Map<String, String> sources() {
        return Map.ofEntries(
                Map.entry(SigningKeySource.FILE, SigningKeySource.content()),
                Map.entry("org/ozimdb/test/offline/Person.java", personClass()),
                Map.entry("org/ozimdb/test/offline/Link.java", linkClass()),
                Map.entry("org/ozimdb/test/offline/Holder.java", holderClass()),
                Map.entry("org/ozimdb/test/offline/CounterV1.java", counterV1Class()),
                Map.entry("org/ozimdb/test/offline/CounterV2.java", counterV2Class()),
                Map.entry("org/ozimdb/test/offline/Conv.java", convClass()),
                Map.entry("org/ozimdb/test/offline/Color.java", colorClass()),
                Map.entry("org/ozimdb/test/offline/Money.java", moneyClass()),
                Map.entry("org/ozimdb/test/offline/MoneyAdapter.java", moneyAdapterClass()),
                Map.entry("org/ozimdb/test/offline/Types.java", typesClass()),
                Map.entry("org/ozimdb/test/offline/Rec.java", recClass()),
                Map.entry("org/ozimdb/test/offline/Boom.java", boomClass()),
                Map.entry("org/ozimdb/test/offline/FinalPerson.java", finalPersonClass()),
                Map.entry("org/ozimdb/test/offline/OfflineMain.java", mainSource()));
    }

    static String personClass() {
        return """
                package org.ozimdb.test.offline;

                public final class Person {

                    private String name;
                    private int age;

                    public Person() {
                    }

                    public Person(String name, int age) {
                        this.name = name;
                        this.age = age;
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public int getAge() {
                        return age;
                    }

                    public void setAge(int age) {
                        this.age = age;
                    }
                }
                """;
    }

    static String linkClass() {
        return """
                package org.ozimdb.test.offline;

                public final class Link {

                    private String label;
                    private Link next;
                    private Person friend;

                    public Link() {
                    }

                    public String getLabel() {
                        return label;
                    }

                    public void setLabel(String label) {
                        this.label = label;
                    }

                    public Link getNext() {
                        return next;
                    }

                    public void setNext(Link next) {
                        this.next = next;
                    }

                    public Person getFriend() {
                        return friend;
                    }

                    public void setFriend(Person friend) {
                        this.friend = friend;
                    }
                }
                """;
    }

    static String holderClass() {
        return """
                package org.ozimdb.test.offline;

                import java.util.List;
                import java.util.Map;

                public final class Holder {

                    private List<Person> people;
                    private Map<String, Person> byName;

                    public Holder() {
                    }

                    public List<Person> getPeople() {
                        return people;
                    }

                    public void setPeople(List<Person> people) {
                        this.people = people;
                    }

                    public Map<String, Person> getByName() {
                        return byName;
                    }

                    public void setByName(Map<String, Person> byName) {
                        this.byName = byName;
                    }
                }
                """;
    }

    static String counterV1Class() {
        return """
                package org.ozimdb.test.offline;

                public final class CounterV1 {

                    private long value;

                    public CounterV1() {
                    }

                    public CounterV1(long value) {
                        this.value = value;
                    }

                    public long getValue() {
                        return value;
                    }

                    public void setValue(long value) {
                        this.value = value;
                    }
                }
                """;
    }

    static String counterV2Class() {
        return """
                package org.ozimdb.test.offline;

                public final class CounterV2 {

                    private String value;

                    public CounterV2() {
                    }

                    public CounterV2(String value) {
                        this.value = value;
                    }

                    public String getValue() {
                        return value;
                    }

                    public void setValue(String value) {
                        this.value = value;
                    }
                }
                """;
    }

    static String convClass() {
        return """
                package org.ozimdb.test.offline;

                import java.util.LinkedHashMap;
                import java.util.Map;
                import org.ozim.db.api.schema.ClassId;
                import org.ozim.db.api.schema.FieldId;
                import org.ozim.db.api.schema.IRObject;
                import org.ozim.db.api.schema.IRValue;
                import org.ozim.db.api.schema.Upcaster;
                import org.ozim.db.api.schema.UpcasterId;

                public final class Conv implements Upcaster {

                    public static int executions;

                    @Override
                    public UpcasterId id() {
                        return UpcasterId.of("counter-1-2");
                    }

                    @Override
                    public ClassId classId() {
                        return ClassId.of(104);
                    }

                    @Override
                    public int fromVersion() {
                        return 1;
                    }

                    @Override
                    public int toVersion() {
                        return 2;
                    }

                    @Override
                    public IRObject upgrade(IRObject source) {
                        executions++;
                        Map<FieldId, IRValue> fields = new LinkedHashMap<>(source.fields());
                        IRValue value = fields.get(FieldId.of(1));
                        long number = ((IRValue.IntegralValue) value).value();
                        fields.put(FieldId.of(1), new IRValue.StringValue(Long.toString(number)));
                        return new IRObject(source.classId(), 2, fields);
                    }
                }
                """;
    }

    static String colorClass() {
        return """
                package org.ozimdb.test.offline;

                public enum Color {
                    RED, GREEN, BLUE
                }
                """;
    }

    static String moneyClass() {
        return """
                package org.ozimdb.test.offline;

                public final class Money {

                    private long cents;

                    public Money() {
                    }

                    public Money(long cents) {
                        this.cents = cents;
                    }

                    public long getCents() {
                        return cents;
                    }

                    public void setCents(long cents) {
                        this.cents = cents;
                    }
                }
                """;
    }

    static String moneyAdapterClass() {
        return """
                package org.ozimdb.test.offline;

                import java.nio.ByteBuffer;
                import org.ozim.db.api.adapter.AdapterId;
                import org.ozim.db.api.adapter.TypeAdapter;
                import org.ozim.db.api.schema.IRValue;

                public final class MoneyAdapter implements TypeAdapter<Money> {

                    private final int version;

                    public MoneyAdapter(int version) {
                        this.version = version;
                    }

                    @Override
                    public AdapterId id() {
                        return AdapterId.of("money");
                    }

                    @Override
                    public int version() {
                        return version;
                    }

                    @Override
                    public IRValue encode(Money value) {
                        byte[] bytes = ByteBuffer.allocate(8).putLong(value.getCents()).array();
                        return new IRValue.OpaqueValue(AdapterId.of("money"), version, bytes);
                    }

                    @Override
                    public Money decode(IRValue value) {
                        byte[] bytes = ((IRValue.OpaqueValue) value).value();
                        return new Money(ByteBuffer.wrap(bytes).getLong());
                    }
                }
                """;
    }

    static String typesClass() {
        return """
                package org.ozimdb.test.offline;

                import java.math.BigDecimal;
                import java.math.BigInteger;
                import java.time.Duration;
                import java.time.Instant;
                import java.time.LocalDate;
                import java.time.Period;
                import java.util.List;
                import java.util.Map;
                import java.util.Optional;
                import java.util.Set;
                import java.util.UUID;

                public final class Types {

                    private boolean flag;
                    private byte small;
                    private short shr;
                    private int num;
                    private long big;
                    private float ratio;
                    private double precise;
                    private char letter;
                    private String text;
                    private BigDecimal decimal;
                    private BigInteger integer;
                    private UUID uuid;
                    private byte[] blob;
                    private Color shade;
                    private Instant opened;
                    private Duration length;
                    private Period period;
                    private LocalDate date;
                    private Money money;
                    private Set<String> tags;
                    private Map<String, Integer> scores;
                    private List<String> items;
                    private Optional<String> maybe;
                    private Optional<String> emptyOpt;
                    private int[] numbers;

                    public Types() {
                    }

                    public boolean isFlag() { return flag; }
                    public void setFlag(boolean flag) { this.flag = flag; }
                    public byte getSmall() { return small; }
                    public void setSmall(byte small) { this.small = small; }
                    public short getShr() { return shr; }
                    public void setShr(short shr) { this.shr = shr; }
                    public int getNum() { return num; }
                    public void setNum(int num) { this.num = num; }
                    public long getBig() { return big; }
                    public void setBig(long big) { this.big = big; }
                    public float getRatio() { return ratio; }
                    public void setRatio(float ratio) { this.ratio = ratio; }
                    public double getPrecise() { return precise; }
                    public void setPrecise(double precise) { this.precise = precise; }
                    public char getLetter() { return letter; }
                    public void setLetter(char letter) { this.letter = letter; }
                    public String getText() { return text; }
                    public void setText(String text) { this.text = text; }
                    public BigDecimal getDecimal() { return decimal; }
                    public void setDecimal(BigDecimal decimal) { this.decimal = decimal; }
                    public BigInteger getInteger() { return integer; }
                    public void setInteger(BigInteger integer) { this.integer = integer; }
                    public UUID getUuid() { return uuid; }
                    public void setUuid(UUID uuid) { this.uuid = uuid; }
                    public byte[] getBlob() { return blob; }
                    public void setBlob(byte[] blob) { this.blob = blob; }
                    public Color getShade() { return shade; }
                    public void setShade(Color shade) { this.shade = shade; }
                    public Instant getOpened() { return opened; }
                    public void setOpened(Instant opened) { this.opened = opened; }
                    public Duration getLength() { return length; }
                    public void setLength(Duration length) { this.length = length; }
                    public Period getPeriod() { return period; }
                    public void setPeriod(Period period) { this.period = period; }
                    public LocalDate getDate() { return date; }
                    public void setDate(LocalDate date) { this.date = date; }
                    public Money getMoney() { return money; }
                    public void setMoney(Money money) { this.money = money; }
                    public Set<String> getTags() { return tags; }
                    public void setTags(Set<String> tags) { this.tags = tags; }
                    public Map<String, Integer> getScores() { return scores; }
                    public void setScores(Map<String, Integer> scores) { this.scores = scores; }
                    public List<String> getItems() { return items; }
                    public void setItems(List<String> items) { this.items = items; }
                    public Optional<String> getMaybe() { return maybe; }
                    public void setMaybe(Optional<String> maybe) { this.maybe = maybe; }
                    public Optional<String> getEmptyOpt() { return emptyOpt; }
                    public void setEmptyOpt(Optional<String> emptyOpt) { this.emptyOpt = emptyOpt; }
                    public int[] getNumbers() { return numbers; }
                    public void setNumbers(int[] numbers) { this.numbers = numbers; }
                }
                """;
    }

    static String recClass() {
        return """
                package org.ozimdb.test.offline;

                public record Rec(String name, int age) {
                }
                """;
    }

    static String boomClass() {
        return """
                package org.ozimdb.test.offline;

                public final class Boom {

                    public static boolean fail;

                    private String label;

                    public Boom() {
                        if (fail) {
                            throw new IllegalStateException("boom constructor");
                        }
                    }

                    public Boom(String label) {
                        this.label = label;
                    }

                    public String getLabel() {
                        return label;
                    }

                    public void setLabel(String label) {
                        this.label = label;
                    }
                }
                """;
    }

    static String finalPersonClass() {
        return """
                package org.ozimdb.test.offline;

                public final class FinalPerson {

                    private final String name;
                    private int age;

                    public FinalPerson() {
                        this.name = "unset";
                    }

                    public String getName() {
                        return name;
                    }

                    public int getAge() {
                        return age;
                    }

                    public void setAge(int age) {
                        this.age = age;
                    }
                }
                """;
    }

    static String mainSource() {
        return """
                package org.ozimdb.test.offline;

                import java.lang.reflect.Field;
                import java.math.BigDecimal;
                import java.math.BigInteger;
                import java.nio.file.Path;
                import java.security.KeyPair;
                import java.time.Duration;
                import java.time.Instant;
                import java.time.LocalDate;
                import java.time.Period;
                import java.util.ArrayList;
                import java.util.HashMap;
                import java.util.LinkedHashMap;
                import java.util.LinkedHashSet;
                import java.util.List;
                import java.util.Map;
                import java.util.Optional;
                import java.util.TreeMap;
                import java.util.UUID;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.DatabaseBuilder;
                import org.ozim.db.api.Oid;
                import org.ozim.db.api.ReadTransaction;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.TransactionId;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.exception.DurabilityException;
                import org.ozim.db.api.exception.OfflineHistoryException;
                import org.ozim.db.api.exception.SchemaException;
                import org.ozim.db.api.history.HistoricalState;
                import org.ozim.db.api.history.HistoryTarget;
                import org.ozim.db.api.history.HydrationOptions;
                import org.ozim.db.api.history.MaterializedHistory;
                import org.ozim.db.api.history.OfflineHistory;
                import org.ozim.db.api.history.OfflineOptions;
                import org.ozim.db.api.history.ResolvedHistoryTarget;
                import org.ozim.db.api.history.RestoreOptions;
                import org.ozim.db.api.history.RestoreResult;
                import org.ozim.db.api.index.IndexDefinition;
                import org.ozim.db.api.index.IndexId;
                import org.ozim.db.api.index.Tokenizer;
                import org.ozim.db.api.index.TokenizerId;
                import org.ozim.db.api.integrity.IntegrityConfig;
                import org.ozim.db.api.integrity.IntegrityMode;
                import org.ozim.db.api.integrity.KeyId;
                import org.ozim.db.api.integrity.SigningKey;
                import org.ozim.db.api.integrity.VerificationKey;
                import org.ozim.db.api.integrity.VerificationKeyProvider;
                import org.ozim.db.api.query.FieldAccessor;
                import org.ozim.db.api.query.FieldRef;
                import org.ozim.db.api.query.Predicate;
                import org.ozim.db.api.schema.ClassId;
                import org.ozim.db.api.schema.FieldId;
                import org.ozim.db.api.schema.IRValue;
                import org.ozim.db.api.schema.MigrationPath;
                import org.ozim.db.api.schema.SchemaBindings;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.api.schema.Upcaster;
                import org.ozim.db.test.support.storage.EngineQueryPlanRecorder;
                import org.ozim.db.test.support.storage.QueryPlanRecorder;
                import org.ozimdb.test.key.FixtureSigningKey;

                public final class OfflineMain {

                    private static final KeyId KEY_ID = KeyId.of("fixture-key");
                    private static final ClassId PERSON = ClassId.of(101);
                    private static final ClassId LINK = ClassId.of(102);
                    private static final ClassId HOLDER = ClassId.of(103);
                    private static final ClassId COUNTER = ClassId.of(104);
                    private static final ClassId TYPES = ClassId.of(105);
                    private static final ClassId REC = ClassId.of(106);
                    private static final ClassId BOOM = ClassId.of(107);

                    private static Path directory;
                    private static IntegrityMode mode;
                    private static final Map<String, String> options = new HashMap<>();

                    private OfflineMain() {
                    }

                    public static void main(String[] args) throws Exception {
                        directory = Path.of(args[0]);
                        for (int index = 1; index < args.length; index++) {
                            int equals = args[index].indexOf('=');
                            if (equals > 0) {
                                options.put(args[index].substring(0, equals), args[index].substring(equals + 1));
                            }
                        }
                        mode = IntegrityMode.valueOf(options.getOrDefault("mode", "NONE"));
                        print("mode.name", mode.name());
                        String scenario = options.getOrDefault("scenario", "build");
                        switch (scenario) {
                            case "build" -> build();
                            case "buildRestore" -> buildRestore();
                            case "restore" -> restore();
                            case "busy" -> busy();
                            case "leaseFailure" -> leaseFailure();
                            case "exportSyncFailure" -> exportSyncFailure();
                            case "restoreSyncFailure" -> restoreSyncFailure();
                            case "reconstruct" -> reconstruct();
                            case "export" -> export();
                            case "materialize" -> materialize();
                            default -> throw new IllegalArgumentException("Unknown scenario " + scenario);
                        }
                        print("scenario.ok", "true");
                    }

                    // ---- build ----

                    private static void build() throws Exception {
                        KeyPair signer = mode == IntegrityMode.SIGNED_HASH_CHAIN ? FixtureSigningKey.pair() : null;
                        List<VerificationKey> trusted = signer == null
                                ? List.of()
                                : List.of(new VerificationKey(KEY_ID, signer.getPublic()));
                        try (AutoCloseable checkpoints = installCheckpointControl()) {
                            try (Database database = openSigned(signer, trusted)) {
                                if ("true".equals(options.get("genesisOnly"))) {
                                    print("build.genesisOnly", "true");
                                    return;
                                }
                                Oid aOid;
                                Oid bOid;
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(personDefinition());
                                    aOid = tx.persist(new Person("A0", 0));
                                    bOid = tx.persist(new Person("B0", 0));
                                    print("build.tx1", tx.id().value());
                                    print("build.a", aOid.value());
                                    print("build.b", bOid.value());
                                    tx.commit();
                                }
                                // Keep the tx1/tx2 commit timestamps well apart so the
                                // suites can derive a strictly-between instant from the
                                // observed timestamps even on coarse wall clocks.
                                Thread.sleep(5);
                                requestCheckpoint(checkpoints);
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(linkDefinition(), holderDefinition());
                                    Person a = tx.get(aOid, Person.class);
                                    Person b = tx.get(bOid, Person.class);
                                    Link link = new Link();
                                    link.setLabel("lk");
                                    link.setFriend(a);
                                    link.setNext(link);
                                    Oid linkOid = tx.persist(link);
                                    Holder holder = new Holder();
                                    holder.setPeople(List.of(a, b));
                                    Map<String, Person> byName = new LinkedHashMap<>();
                                    byName.put("a", a);
                                    holder.setByName(byName);
                                    Oid holderOid = tx.persist(holder);
                                    tx.update(aOid, new Person("A0", 1));
                                    print("build.tx2", tx.id().value());
                                    print("build.link", linkOid.value());
                                    print("build.holder", holderOid.value());
                                    tx.commit();
                                }
                                requestCheckpoint(checkpoints);
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(personDefinition());
                                    Object id1 = tx.indexes().define(
                                            IndexDefinition.builder(Person.class).singleField(Person::getName).build());
                                    Object id2 = tx.indexes().define(
                                            IndexDefinition.builder(Person.class).composite(Person::getName, Person::getAge).build());
                                    Object id3 = tx.indexes().define(
                                            IndexDefinition.builder(Person.class).fullText(Person::getName).build());
                                    print("build.tx3", tx.id().value());
                                    print("build.index1", id1);
                                    print("build.index2", id2);
                                    print("build.index3", id3);
                                    tx.commit();
                                }
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(counterV1Definition());
                                    Oid counterOid = tx.persist(new CounterV1(9L));
                                    print("build.tx4", tx.id().value());
                                    print("build.counter", counterOid.value());
                                    tx.commit();
                                }
                                requestCheckpoint(checkpoints);
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(counterV2Definition());
                                    print("build.tx5", tx.id().value());
                                    tx.commit();
                                }
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(typesDefinition(), recDefinition(), boomDefinition());
                                    Oid typesOid = tx.persist(typesValue());
                                    Oid recOid = tx.persist(new Rec("r0", 7));
                                    Oid boomOid = tx.persist(new Boom("b0"));
                                    Oid cOid = tx.persist(new Person("C0", 3));
                                    print("build.tx6", tx.id().value());
                                    print("build.types", typesOid.value());
                                    print("build.rec", recOid.value());
                                    print("build.boom", boomOid.value());
                                    print("build.c", cOid.value());
                                    tx.commit();
                                }
                                requestCheckpoint(checkpoints);
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(personDefinition());
                                    tx.delete(Oid.of(Long.parseLong(options.getOrDefault("deleteOid", "9"))));
                                    print("build.tx7", tx.id().value());
                                    tx.commit();
                                }
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(personDefinition());
                                    tx.persist(new Person("X9", 9));
                                    print("build.tx8aborted", tx.id().value());
                                    tx.rollback();
                                }
                            }
                        }
                    }

                    private static Types typesValue() {
                        Types types = new Types();
                        types.setFlag(true);
                        types.setSmall((byte) -5);
                        types.setShr((short) 32000);
                        types.setNum(-42);
                        types.setBig(1234567890123L);
                        types.setRatio(1.5f);
                        types.setPrecise(Double.NaN);
                        types.setLetter('Z');
                        types.setText("h" + (char) 233 + "llo \\"q\\" \\\\ \\n\\t " + (char) 0x20AC);
                        types.setDecimal(new BigDecimal("123.4500"));
                        types.setInteger(new BigInteger("123456789012345678901234567890"));
                        types.setUuid(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"));
                        types.setBlob(new byte[] {0, 1, 2, (byte) 0xFF});
                        types.setShade(Color.GREEN);
                        types.setOpened(Instant.parse("2026-01-02T03:04:05.123456789Z"));
                        types.setLength(Duration.parse("PT90.000000005S"));
                        types.setPeriod(Period.parse("P1Y2M3D"));
                        types.setDate(LocalDate.parse("2026-02-03"));
                        types.setMoney(new Money(2599L));
                        types.setTags(new LinkedHashSet<>(List.of("b", "a", "c")));
                        Map<String, Integer> scores = new LinkedHashMap<>();
                        scores.put("z", 1);
                        scores.put("a", 2);
                        types.setScores(scores);
                        types.setItems(List.of("x", "y"));
                        types.setMaybe(Optional.of("v"));
                        types.setEmptyOpt(Optional.empty());
                        types.setNumbers(new int[] {3, 1, 2});
                        return types;
                    }

                    // ---- restore source build ----

                    public static final class CaseTokenizer implements Tokenizer {

                        @Override
                        public TokenizerId id() {
                            return TokenizerId.of("case-sensitive");
                        }

                        @Override
                        public List<String> tokenize(String text) {
                            if (text == null) {
                                throw new IllegalArgumentException("Text cannot be null");
                            }
                            List<String> tokens = new ArrayList<>();
                            StringBuilder current = new StringBuilder();
                            text.codePoints().forEach(codePoint -> {
                                if (Character.isLetterOrDigit(codePoint)) {
                                    current.appendCodePoint(codePoint);
                                } else if (current.length() > 0) {
                                    tokens.add(current.toString());
                                    current.setLength(0);
                                }
                            });
                            if (current.length() > 0) {
                                tokens.add(current.toString());
                            }
                            return List.copyOf(tokens);
                        }
                    }

                    private static void buildRestore() throws Exception {
                        KeyPair signer = mode == IntegrityMode.SIGNED_HASH_CHAIN ? FixtureSigningKey.pair() : null;
                        List<VerificationKey> trusted = signer == null
                                ? List.of()
                                : List.of(new VerificationKey(KEY_ID, signer.getPublic()));
                        try (AutoCloseable checkpoints = installCheckpointControl()) {
                            try (Database database = openRestoreBuild(signer, trusted)) {
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(personDefinition(), counterV1Definition());
                                    print("br.a", tx.persist(new Person("A0", 1)).value());
                                    print("br.b", tx.persist(new Person("B0", 2)).value());
                                    print("br.counter", tx.persist(new CounterV1(9L)).value());
                                    print("br.tx1", tx.id().value());
                                    tx.commit();
                                }
                                requestCheckpoint(checkpoints);
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(personDefinition());
                                    print("br.index1", tx.indexes().define(
                                            IndexDefinition.builder(Person.class).singleField(Person::getName).build()).value());
                                    print("br.index2", tx.indexes().define(
                                            IndexDefinition.builder(Person.class)
                                                    .fullText(Person::getName, new CaseTokenizer()).build()).value());
                                    print("br.index3", tx.indexes().define(
                                            IndexDefinition.builder(Person.class).singleField(Person::getAge).build()).value());
                                    print("br.c", tx.persist(new Person("C0", 3)).value());
                                    print("br.tx2", tx.id().value());
                                    tx.commit();
                                }
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(personDefinition());
                                    tx.indexes().drop(IndexId.of(3));
                                    tx.delete(Oid.of(4));
                                    print("br.tx3", tx.id().value());
                                    tx.commit();
                                }
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(counterV2Definition());
                                    print("br.tx4", tx.id().value());
                                    tx.commit();
                                }
                            }
                        }
                    }

                    private static Database openRestoreBuild(KeyPair signer, List<VerificationKey> trusted) {
                        DatabaseBuilder builder = Database.builder(directory).tokenizer(new CaseTokenizer());
                        if (mode != IntegrityMode.NONE) {
                            IntegrityConfig.Builder integrity = IntegrityConfig.builder().mode(mode);
                            if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                                SigningKey signing = new SigningKey(KEY_ID, signer.getPrivate(), signer.getPublic());
                                integrity = integrity.signer(() -> signing).verifier(() -> trusted);
                            }
                            builder = builder.integrity(integrity.build());
                        }
                        return builder.open();
                    }

                    // ---- restore ----

                    private static void restore() throws Exception {
                        Path dest = Path.of(options.get("dest"));
                        String check = options.getOrDefault("check", "none");
                        RestoreOptions.Builder restoreBuilder = RestoreOptions.builder();
                        String targetMode = options.get("targetMode");
                        if (targetMode != null && !targetMode.isEmpty()) {
                            restoreBuilder = restoreBuilder.integrityMode(IntegrityMode.valueOf(targetMode));
                        }
                        if ("fixture".equals(options.get("signer"))) {
                            KeyPair pair = FixtureSigningKey.pair();
                            SigningKey signing = new SigningKey(KEY_ID, pair.getPrivate(), pair.getPublic());
                            restoreBuilder = restoreBuilder.signer(() -> signing);
                        }
                        RestoreResult result = null;
                        try (OfflineHistory history = OfflineHistory.open(directory, offlineOptions())) {
                            print("restore.sourceUuid", history.verificationReport().databaseUuid());
                            result = history.restore(dest, target(), restoreBuilder.build());
                            print("restore.outcome", "restored");
                            print("restore.sourceMode", result.sourceIntegrityMode());
                            print("restore.targetMode", result.targetIntegrityMode());
                            print("restore.counts.schemas", result.counts().schemas());
                            print("restore.counts.indexes", result.counts().indexes());
                            print("restore.counts.objects", result.counts().objects());
                            print("restore.oidHighWater", result.oidHighWater().value());
                            print("restore.resolvedTx", result.resolvedTarget().resolvedTransactionId().value());
                            print("restore.destination", result.destination());
                        } catch (OfflineHistoryException failure) {
                            print("restore.outcome", "failed");
                            print("restore.code", failure.code());
                            print("restore.operation", failure.operation());
                            print("restore.message", String.valueOf(failure.getMessage()));
                            print("restore.cause", failure.getCause() == null
                                    ? "null" : failure.getCause().getClass().getSimpleName());
                            var context = failure.context();
                            print("restore.context.destination",
                                    context == null ? "null" : String.valueOf(context.destination()));
                            print("restore.context.source",
                                    context == null ? "null" : String.valueOf(context.source()));
                            if (context != null && context.verificationReport() != null) {
                                var failedReport = context.verificationReport();
                                failedReport.firstFailure().ifPresentOrElse(
                                        failureDetail -> print("restore.verifyFailure",
                                                failureDetail.code() + "@" + failureDetail.artifact()
                                                        + ":" + failureDetail.expected() + "!=" + failureDetail.actual()
                                                        + ":tx=" + failureDetail.transactionId()),
                                        () -> print("restore.verifyFailure", "none:" + failedReport.status()));
                            }
                            return;
                        } catch (DurabilityException failure) {
                            print("restore.outcome", "durability");
                            print("restore.code", failure.code());
                            print("restore.operation", failure.operation());
                            return;
                        } catch (RuntimeException failure) {
                            print("restore.outcome", "other");
                            print("restore.type", failure.getClass().getSimpleName());
                            print("restore.message", String.valueOf(failure.getMessage()));
                            return;
                        }
                        if (result == null || "none".equals(check)) {
                            return;
                        }
                        IntegrityMode effective = result.targetIntegrityMode();
                        try (OfflineHistory destHistory = OfflineHistory.open(dest, offlineOptionsFor(effective))) {
                            print("dest.status", destHistory.verificationReport().status());
                            print("dest.uuid", destHistory.verificationReport().databaseUuid());
                            HistoricalState genesis = destHistory.reconstruct(
                                    HistoryTarget.atTransaction(TransactionId.genesis()));
                            print("dest.tx0.objects", genesis.objects().size());
                            if (!"genesis".equals(check)) {
                                HistoricalState state = destHistory.reconstruct(
                                        HistoryTarget.atTransaction(TransactionId.of(1)));
                                print("dest.tx1.objects", state.objects().size());
                                print("dest.tx1.oidHighWater", state.oidHighWater().value());
                                var counter = state.objects().get(Oid.of(3));
                                print("dest.tx1.object3.version", counter == null ? "null" : counter.schemaVersion());
                                print("dest.tx1.object3.classId",
                                        counter == null ? "null" : counter.classId().value());
                                List<String> indexIds = new ArrayList<>();
                                state.indexes().all().forEach(d -> indexIds.add(Long.toString(d.indexId().value())));
                                indexIds.sort((a, b) -> Long.compare(Long.parseLong(a), Long.parseLong(b)));
                                print("dest.tx1.indexes", String.join(",", indexIds));
                                List<String> classIds = new ArrayList<>();
                                state.schemas().classes().forEach(id -> classIds.add(Long.toString(id.value())));
                                classIds.sort((a, b) -> Long.compare(Long.parseLong(a), Long.parseLong(b)));
                                print("dest.tx1.classes", String.join(",", classIds));
                                print("dest.tx1.counterCurrent", state.schemas().currentVersion(COUNTER));
                                print("dest.tx1.personCurrent", state.schemas().currentVersion(PERSON));
                                var person1 = state.objects().get(Oid.of(1));
                                IRValue name1 = person1.fields().get(FieldId.of(1));
                                print("dest.tx1.object1.name",
                                        name1 instanceof IRValue.StringValue text ? text.value() : String.valueOf(name1));
                            }
                        }
                        if ("genesis".equals(check)) {
                            try (Database database = destBuilder(dest, effective).open()) {
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(personDefinition());
                                    print("live.genesisNewOid", tx.persist(new Person("G0", 0)).value());
                                    tx.commit();
                                }
                            }
                            return;
                        }
                        try (QueryPlanRecorder plans = EngineQueryPlanRecorder.install()) {
                            try (Database database = destBuilder(dest, effective)
                                    .schema(personDefinition())
                                    .schema(counterV2DefinitionNoPath())
                                    .open()) {
                                try (Session session = database.session(); ReadTransaction read = session.read()) {
                                    print("live.eqNames", names(read.query(Person.class)
                                            .where(FieldRef.field(Person::getName).eq("B0")).list()));
                                    print("live.eqPlan", planOf(plans));
                                    print("live.builtinNames", names(read.query(Person.class)
                                            .where(Predicate.fullText(FieldRef.field(Person::getName), "A0")).list()));
                                    print("live.builtinPlan", planOf(plans));
                                    try {
                                        read.get(Oid.of(3), CounterV2.class);
                                        print("live.counterCode", "none");
                                    } catch (SchemaException failure) {
                                        print("live.counterCode", failure.code());
                                    }
                                }
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(personDefinition());
                                    print("live.newOid", tx.persist(new Person("N0", 9)).value());
                                    print("live.newIndexId", tx.indexes().define(
                                            IndexDefinition.builder(Person.class).singleField(Person::getAge).build()).value());
                                    tx.commit();
                                }
                            }
                            try (Database database = destBuilder(dest, effective)
                                    .tokenizer(new CaseTokenizer())
                                    .schema(personDefinition())
                                    .schema(counterV2Definition())
                                    .open()) {
                                try (Session session = database.session(); ReadTransaction read = session.read()) {
                                    print("bound.customNames", names(read.query(Person.class)
                                            .where(Predicate.fullText(FieldRef.field(Person::getName),
                                                    new CaseTokenizer(), "A0")).list()));
                                    print("bound.customPlan", planOf(plans));
                                    print("bound.counterValue", read.get(Oid.of(3), CounterV2.class).getValue());
                                }
                            }
                        }
                    }

                    private static SchemaDefinition counterV2DefinitionNoPath() {
                        return SchemaDefinition.builder(CounterV2.class)
                                .classId(COUNTER)
                                .field(FieldId.of(1), field(CounterV2.class, "value"), CounterV2::getValue)
                                .build();
                    }

                    private static DatabaseBuilder destBuilder(Path dest, IntegrityMode targetMode) throws Exception {
                        DatabaseBuilder builder = Database.builder(dest);
                        if (targetMode != IntegrityMode.NONE) {
                            IntegrityConfig.Builder integrity = IntegrityConfig.builder().mode(targetMode);
                            if (targetMode == IntegrityMode.SIGNED_HASH_CHAIN) {
                                KeyPair pair = FixtureSigningKey.pair();
                                SigningKey signing = new SigningKey(KEY_ID, pair.getPrivate(), pair.getPublic());
                                VerificationKey trusted = new VerificationKey(KEY_ID, pair.getPublic());
                                integrity = integrity.signer(() -> signing).verifier(() -> List.of(trusted));
                            }
                            builder = builder.integrity(integrity.build());
                        }
                        return builder;
                    }

                    private static OfflineOptions offlineOptionsFor(IntegrityMode targetMode) throws Exception {
                        OfflineOptions.Builder builder = OfflineOptions.builder();
                        if (targetMode == IntegrityMode.SIGNED_HASH_CHAIN) {
                            VerificationKey key = new VerificationKey(KEY_ID, FixtureSigningKey.pair().getPublic());
                            builder = builder.verificationKeys(() -> List.of(key));
                        }
                        return builder.build();
                    }

                    private static String names(List<Person> people) {
                        List<String> joined = new ArrayList<>();
                        people.forEach(person -> joined.add(person.getName()));
                        return String.join(",", joined);
                    }

                    private static String planOf(QueryPlanRecorder recorder) {
                        QueryPlanRecorder.Plan plan = recorder.lastPlan();
                        if (plan == null) {
                            return "none";
                        }
                        List<String> used = new ArrayList<>();
                        plan.usedIndexIds().forEach(id -> used.add(Long.toString(id)));
                        return "op=" + plan.operation()
                                + ";used=" + String.join(",", used)
                                + ";fallback=" + String.join(",", plan.fallbackReasons())
                                + ";residual=" + plan.residual();
                    }

                    // ---- busy ----

                    private static void busy() throws Exception {
                        KeyPair signer = mode == IntegrityMode.SIGNED_HASH_CHAIN ? FixtureSigningKey.pair() : null;
                        List<VerificationKey> trusted = signer == null
                                ? List.of()
                                : List.of(new VerificationKey(KEY_ID, signer.getPublic()));
                        Database live = openSigned(signer, trusted);
                        try {
                            try (OfflineHistory ignored = OfflineHistory.open(directory, offlineOptions())) {
                                print("busy.whileLive", "opened");
                            } catch (OfflineHistoryException failure) {
                                print("busy.whileLive", failure.code());
                                print("busy.whileLive.source", failure.context() == null ? "null" : failure.context().source());
                            }
                        } finally {
                            live.close();
                        }
                        try (OfflineHistory first = OfflineHistory.open(directory, offlineOptions())) {
                            print("busy.afterLiveClose", "opened");
                            try (OfflineHistory second = OfflineHistory.open(directory, offlineOptions())) {
                                print("busy.whileOffline", "opened");
                            } catch (OfflineHistoryException failure) {
                                print("busy.whileOffline", failure.code());
                            }
                        }
                        try (Database reopened = openSigned(signer, trusted)) {
                            print("busy.liveAgain", "opened");
                        }
                    }

                    // ---- leaseFailure ----

                    private static void leaseFailure() throws Exception {
                        java.nio.file.Path lock = directory.resolve("LOCK");
                        var original = java.nio.file.Files.getPosixFilePermissions(lock);
                        try {
                            java.nio.file.Files.setPosixFilePermissions(lock, java.util.Set.of());
                            try (OfflineHistory ignored = OfflineHistory.open(directory, offlineOptions())) {
                                print("lease.unwritable", "opened");
                            } catch (DurabilityException failure) {
                                print("lease.unwritable", failure.getClass().getSimpleName() + ":" + failure.code());
                            } catch (RuntimeException failure) {
                                print("lease.unwritable", "runtime:" + failure.getClass().getSimpleName());
                            }
                        } finally {
                            java.nio.file.Files.setPosixFilePermissions(lock, original);
                        }
                        String lockPath = lock.toAbsolutePath().normalize().toString();
                        System.setSecurityManager(new SecurityManager() {
                            @Override
                            public void checkWrite(String file) {
                                if (file != null && (file.equals(lockPath) || file.endsWith("/LOCK"))) {
                                    throw new SecurityException("LOCK write denied by fixture");
                                }
                            }
                            @Override
                            public void checkPermission(java.security.Permission perm) {
                                if (perm instanceof java.io.FilePermission
                                        && perm.getName() != null
                                        && perm.getName().endsWith("LOCK")
                                        && perm.getActions().contains("write")) {
                                    throw new SecurityException("LOCK write denied by fixture");
                                }
                            }
                        });
                        try {
                            try (OfflineHistory ignored = OfflineHistory.open(directory, offlineOptions())) {
                                print("lease.security", "opened");
                            } catch (SecurityException failure) {
                                print("lease.security", "SecurityException");
                            } catch (RuntimeException failure) {
                                print("lease.security", "runtime:" + failure.getClass().getSimpleName());
                            }
                        } finally {
                            System.setSecurityManager(null);
                        }
                        try (OfflineHistory history = OfflineHistory.open(directory, offlineOptions())) {
                            print("lease.recovered", "opened");
                        }
                    }

                    // ---- publicationSyncFailure ----

                    private static org.ozim.db.test.support.fault.FaultRecorder installSyncFault(java.nio.file.Path parent) {
                        var plan = org.ozim.db.test.support.fault.FaultPlan
                                .at(org.ozim.db.test.support.fault.FaultEvent.BEFORE_DIRECTORY_SYNC,
                                        org.ozim.db.test.support.fault.InjectionMode.BEFORE)
                                .onArtifact(org.ozim.db.test.support.fault.FaultEvent.BEFORE_DIRECTORY_SYNC,
                                        parent.toAbsolutePath().normalize().toString(), 0);
                        var recorder = new org.ozim.db.test.support.fault.FaultRecorder();
                        org.ozim.db.test.support.storage.EngineSeamInjection.fault(plan, recorder);
                        return recorder;
                    }

                    private static void clearSyncFault() {
                        if (org.ozim.db.test.support.storage.EngineSeamInjection.isInstalled()) {
                            org.ozim.db.test.support.storage.EngineSeamInjection.clear();
                        }
                    }

                    private static void exportSyncFailure() throws Exception {
                        Path output = Path.of(options.get("output"));
                        installSyncFault(output.toAbsolutePath().normalize().getParent());
                        try (OfflineHistory history = OfflineHistory.open(directory, offlineOptions())) {
                            clearSyncFault();
                            try {
                                history.export(output, target());
                                print("outcome", "exported");
                            } catch (OfflineHistoryException failure) {
                                print("outcome", "failed");
                                print("exception.code", failure.code());
                                print("exception.message", String.valueOf(failure.getMessage()));
                            }
                        } finally {
                            clearSyncFault();
                        }
                        print("output.exists", java.nio.file.Files.exists(output));
                    }

                    private static void restoreSyncFailure() throws Exception {
                        Path dest = Path.of(options.get("dest"));
                        installSyncFault(dest.toAbsolutePath().normalize().getParent());
                        try (OfflineHistory history = OfflineHistory.open(directory, offlineOptions())) {
                            clearSyncFault();
                            try {
                                history.restore(dest, target(), RestoreOptions.builder().build());
                                print("restore.outcome", "restored");
                            } catch (OfflineHistoryException failure) {
                                print("restore.outcome", "failed");
                                print("exception.code", failure.code());
                                print("exception.message", String.valueOf(failure.getMessage()));
                            }
                        } finally {
                            clearSyncFault();
                        }
                        print("dest.exists", java.nio.file.Files.exists(dest));
                    }

                    // ---- reconstruct ----

                    private static void reconstruct() throws Exception {
                        try (OfflineHistory history = OfflineHistory.open(directory, offlineOptions())) {
                            HistoricalState state = history.reconstruct(target());
                            print("outcome", "reconstructed");
                            printState(state);
                            printCloseSemantics(history);
                        } catch (OfflineHistoryException failure) {
                            print("outcome", "failed");
                            print("exception.code", failure.code());
                            print("exception.operation", failure.operation());
                            var context = failure.context();
                            print("exception.context.source", context == null ? "null" : String.valueOf(context.source()));
                            print("exception.context.resolvedTx", context == null || context.resolvedTarget() == null
                                    ? "null" : context.resolvedTarget().resolvedTransactionId().value());
                        } catch (RuntimeException failure) {
                            print("outcome", "other");
                            print("exception.type", failure.getClass().getSimpleName());
                            print("exception.message", String.valueOf(failure.getMessage()));
                            for (int index = 0; index < Math.min(4, failure.getStackTrace().length); index++) {
                                print("exception.frame." + index, failure.getStackTrace()[index]);
                            }
                        }
                    }

                    private static void printCloseSemantics(OfflineHistory history) {
                        history.close();
                        history.close();
                        print("close.second", "called");
                        print("afterClose.reportStatus", history.verificationReport().status());
                        try {
                            history.reconstruct(target());
                            print("afterClose.reconstruct", "returned");
                        } catch (IllegalStateException failure) {
                            print("afterClose.reconstruct", "IllegalStateException");
                        }
                    }

                    private static void printState(HistoricalState state) {
                        ResolvedHistoryTarget target = state.target();
                        print("target.resolvedTx", target.resolvedTransactionId().value());
                        print("target.ts", String.valueOf(target.commitTimestamp()));
                        print("target.mutationCount", String.valueOf(target.mutationCount()));
                        print("target.digest", target.mutationDigest() == null ? "null" : hex(target.mutationDigest()));
                        print("target.chainHead", target.chainHead() == null ? "null" : hex(target.chainHead()));
                        print("target.signingKeyId", target.signingKeyId() == null
                                ? "null" : target.signingKeyId().value());
                        print("target.oidHighWater", target.oidHighWater().value());
                        print("state.oidHighWater", state.oidHighWater().value());
                        print("state.objects.count", state.objects().size());
                        for (Oid oid : sorted(state.objects().keySet())) {
                            var object = state.objects().get(oid);
                            print("state.object." + oid.value() + ".classId", object.classId().value());
                            print("state.object." + oid.value() + ".version", object.schemaVersion());
                            if (object.classId().equals(PERSON)) {
                                IRValue name = object.fields().get(FieldId.of(1));
                                IRValue age = object.fields().get(FieldId.of(2));
                                print("state.object." + oid.value() + ".name",
                                        name instanceof IRValue.StringValue text ? text.value() : String.valueOf(name));
                                print("state.object." + oid.value() + ".age",
                                        age instanceof IRValue.IntegralValue number ? number.value() : String.valueOf(age));
                            }
                            if (object.classId().equals(COUNTER)) {
                                IRValue value = object.fields().get(FieldId.of(1));
                                print("state.object." + oid.value() + ".counterValue",
                                        value instanceof IRValue.IntegralValue number
                                                ? "int:" + number.value()
                                                : value instanceof IRValue.StringValue text
                                                        ? "string:" + text.value()
                                                        : String.valueOf(value));
                            }
                        }
                        List<String> indexIds = new ArrayList<>();
                        state.indexes().all().forEach(d -> indexIds.add(Long.toString(d.indexId().value())));
                        indexIds.sort(null);
                        print("state.indexes.count", indexIds.size());
                        print("state.indexes.ids", String.join(",", indexIds));
                        List<String> classIds = new ArrayList<>();
                        state.schemas().classes().forEach(id -> classIds.add(Long.toString(id.value())));
                        classIds.sort((a, b) -> Long.compare(Long.parseLong(a), Long.parseLong(b)));
                        print("state.schemas.classes", String.join(",", classIds));
                        for (String classId : classIds) {
                            print("state.schema." + classId + ".currentVersion",
                                    state.schemas().currentVersion(ClassId.of(Long.parseLong(classId))));
                        }
                        try {
                            print("state.catalog.personClassId", state.schemas().classId(Person.class).value());
                        } catch (SchemaException failure) {
                            print("state.catalog.personClassId", "SchemaException:" + failure.code());
                        }
                    }

                    // ---- export ----

                    private static void export() throws Exception {
                        Path output = Path.of(options.get("output"));
                        try (OfflineHistory history = OfflineHistory.open(directory, offlineOptions())) {
                            history.export(output, target());
                            print("outcome", "exported");
                            print("output.exists", java.nio.file.Files.exists(output));
                        } catch (OfflineHistoryException failure) {
                            print("outcome", "failed");
                            print("exception.code", failure.code());
                            var context = failure.context();
                            print("exception.context.output", context == null ? "null" : String.valueOf(context.output()));
                        } catch (RuntimeException failure) {
                            print("outcome", "other");
                            print("exception.type", failure.getClass().getSimpleName());
                            print("exception.code", failure.getClass().getSimpleName());
                            print("exception.message", String.valueOf(failure.getMessage()));
                            if (failure instanceof org.ozim.db.api.exception.OzimdbException ozim) {
                                print("exception.ozimCode", ozim.code());
                            }
                        }
                    }

                    // ---- materialize ----

                    private static void materialize() throws Exception {
                        String variant = options.getOrDefault("variant", "ok");
                        if ("boom".equals(variant)) {
                            Boom.fail = true;
                        }
                        try (OfflineHistory history = OfflineHistory.open(directory, offlineOptions())) {
                            HistoricalState state = history.reconstruct(target());
                            print("raw.outcome", "reconstructed");
                            print("raw.objects.count", state.objects().size());
                            try {
                                MaterializedHistory result = history.materialize(target(), hydrationOptions(variant));
                                print("mat.outcome", "materialized");
                                printMat(result);
                            } catch (OfflineHistoryException failure) {
                                print("mat.outcome", "failed");
                                print("mat.code", failure.code());
                                var context = failure.context();
                                print("mat.oid", context == null || context.oid() == null ? "null" : context.oid().value());
                                print("mat.classId", context == null || context.classId() == null
                                        ? "null" : context.classId().value());
                                print("mat.fieldId", context == null || context.fieldId() == null
                                        ? "null" : context.fieldId().value());
                                print("mat.sourceVersion", context == null ? "null" : context.sourceSchemaVersion());
                                print("mat.targetVersion", context == null ? "null" : context.targetSchemaVersion());
                                print("mat.upcasterId", context == null || context.upcasterId() == null
                                        ? "null" : context.upcasterId().value());
                            }
                        }
                    }

                    private static void printMat(MaterializedHistory result) {
                        Map<Oid, Object> objects = result.objects();
                        print("mat.objects.count", objects.size());
                        Person a = (Person) objects.get(Oid.of(1));
                        if (a != null) {
                            print("mat.person1.name", a.getName());
                            print("mat.person1.age", a.getAge());
                        }
                        Link link = (Link) objects.get(Oid.of(3));
                        if (link != null) {
                            print("mat.link.label", link.getLabel());
                            print("mat.link.self", link.getNext() == link);
                            print("mat.link.friendSame", link.getFriend() == a);
                        }
                        Holder holder = (Holder) objects.get(Oid.of(4));
                        if (holder != null) {
                            print("mat.holder.shared0", holder.getPeople().get(0) == a);
                            print("mat.holder.shared1", holder.getByName().get("a") == a);
                            print("mat.holder.peopleSize", holder.getPeople().size());
                        }
                        CounterV2 counter = (CounterV2) objects.get(Oid.of(5));
                        if (counter != null) {
                            print("mat.counter.value", counter.getValue());
                            print("mat.counter.upcasterExecutions", Conv.executions);
                        }
                        Types types = (Types) objects.get(Oid.of(6));
                        if (types != null) {
                            print("mat.types.flag", types.isFlag());
                            print("mat.types.num", types.getNum());
                            print("mat.types.letter", types.getLetter());
                            print("mat.types.shade", types.getShade());
                            print("mat.types.money", types.getMoney().getCents());
                            print("mat.types.tags", types.getTags());
                            print("mat.types.maybe", types.getMaybe());
                            print("mat.types.emptyEmpty", types.getEmptyOpt().isEmpty());
                            print("mat.types.numbers", java.util.Arrays.toString(types.getNumbers()));
                            print("mat.types.preciseNaN", Double.isNaN(types.getPrecise()));
                        }
                        Rec rec = (Rec) objects.get(Oid.of(7));
                        if (rec != null) {
                            print("mat.rec.name", rec.name());
                            print("mat.rec.age", rec.age());
                        }
                        Boom boom = (Boom) objects.get(Oid.of(8));
                        if (boom != null) {
                            print("mat.boom.label", boom.getLabel());
                        }
                    }

                    private static <T, V> FieldAccessor<T, V> acc(FieldAccessor<T, V> accessor) {
                        return accessor;
                    }

                    private static HydrationOptions hydrationOptions(String variant) {
                        if ("okEarly".equals(variant)) {
                            SchemaBindings.Builder early = SchemaBindings.builder()
                                    .bind(Person.class, PERSON, 1)
                                    .field(FieldId.of(1), acc(Person::getName))
                                    .field(FieldId.of(2), acc(Person::getAge))
                                    .bind(Link.class, LINK, 1)
                                    .field(FieldId.of(1), acc(Link::getLabel))
                                    .field(FieldId.of(2), acc(Link::getNext))
                                    .field(FieldId.of(3), acc(Link::getFriend))
                                    .bind(Holder.class, HOLDER, 1)
                                    .field(FieldId.of(1), acc(Holder::getPeople))
                                    .field(FieldId.of(2), acc(Holder::getByName));
                            return HydrationOptions.builder().schemaBindings(early.build()).build();
                        }
                        SchemaBindings.Builder bindings = SchemaBindings.builder();
                        if (!"noBindings".equals(variant)) {
                            if ("missingField".equals(variant)) {
                                bindings = bindings.bind(Person.class, PERSON, 1)
                                        .field(FieldId.of(1), acc(Person::getName));
                            } else if ("wrongTarget".equals(variant)) {
                                bindings = bindings.bind(Person.class, PERSON, 99)
                                        .field(FieldId.of(1), acc(Person::getName))
                                        .field(FieldId.of(2), acc(Person::getAge));
                            } else if ("finalField".equals(variant)) {
                                bindings = bindings.bind(FinalPerson.class, PERSON, 1)
                                        .field(FieldId.of(1), acc(FinalPerson::getName))
                                        .field(FieldId.of(2), acc(FinalPerson::getAge));
                            } else {
                                bindings = bindings.bind(Person.class, PERSON, 1)
                                        .field(FieldId.of(1), acc(Person::getName))
                                        .field(FieldId.of(2), acc(Person::getAge));
                            }
                            bindings = bindings
                                    .bind(Link.class, LINK, 1)
                                    .field(FieldId.of(1), acc(Link::getLabel))
                                    .field(FieldId.of(2), acc(Link::getNext))
                                    .field(FieldId.of(3), acc(Link::getFriend))
                                    .bind(Holder.class, HOLDER, 1)
                                    .field(FieldId.of(1), acc(Holder::getPeople))
                                    .field(FieldId.of(2), acc(Holder::getByName))
                                    .bind(CounterV2.class, COUNTER, 2)
                                    .field(FieldId.of(1), acc(CounterV2::getValue))
                                    .bind(Types.class, TYPES, 1)
                                    .field(FieldId.of(1), acc(Types::isFlag))
                                    .field(FieldId.of(2), acc(Types::getSmall))
                                    .field(FieldId.of(3), acc(Types::getShr))
                                    .field(FieldId.of(4), acc(Types::getNum))
                                    .field(FieldId.of(5), acc(Types::getBig))
                                    .field(FieldId.of(6), acc(Types::getRatio))
                                    .field(FieldId.of(7), acc(Types::getPrecise))
                                    .field(FieldId.of(8), acc(Types::getLetter))
                                    .field(FieldId.of(9), acc(Types::getText))
                                    .field(FieldId.of(10), acc(Types::getDecimal))
                                    .field(FieldId.of(11), acc(Types::getInteger))
                                    .field(FieldId.of(12), acc(Types::getUuid))
                                    .field(FieldId.of(13), acc(Types::getBlob))
                                    .field(FieldId.of(14), acc(Types::getShade))
                                    .field(FieldId.of(15), acc(Types::getOpened))
                                    .field(FieldId.of(16), acc(Types::getLength))
                                    .field(FieldId.of(17), acc(Types::getPeriod))
                                    .field(FieldId.of(18), acc(Types::getDate))
                                    .field(FieldId.of(19), acc(Types::getMoney))
                                    .field(FieldId.of(20), acc(Types::getTags))
                                    .field(FieldId.of(21), acc(Types::getScores))
                                    .field(FieldId.of(22), acc(Types::getItems))
                                    .field(FieldId.of(23), acc(Types::getMaybe))
                                    .field(FieldId.of(24), acc(Types::getEmptyOpt))
                                    .field(FieldId.of(25), acc(Types::getNumbers))
                                    .bind(Rec.class, REC, 1)
                                    .field(FieldId.of(1), acc(Rec::name))
                                    .field(FieldId.of(2), acc(Rec::age))
                                    .bind(Boom.class, BOOM, 1)
                                    .field(FieldId.of(1), acc(Boom::getLabel));
                        }
                        HydrationOptions.Builder builder = HydrationOptions.builder().schemaBindings(bindings.build());
                        if (!"noUpcaster".equals(variant)) {
                            builder = builder.upcasters(List.of(new Conv()));
                        }
                        if ("adapterMissing".equals(variant)) {
                            // no adapters supplied
                        } else if ("adapterWrongVersion".equals(variant)) {
                            builder = builder.adapters(List.of(new MoneyAdapter(2)));
                        } else {
                            builder = builder.adapters(List.of(new MoneyAdapter(1)));
                        }
                        return builder.build();
                    }

                    // ---- shared helpers ----

                    private static HistoryTarget target() {
                        String tx = options.get("tx");
                        if (tx != null) {
                            long value = Long.parseLong(tx);
                            return HistoryTarget.atTransaction(
                                    value == 0 ? TransactionId.genesis() : TransactionId.of(value));
                        }
                        String atSec = options.get("atSec");
                        if (atSec != null) {
                            long nano = Long.parseLong(options.getOrDefault("atNano", "0"));
                            return HistoryTarget.atOrBefore(Instant.ofEpochSecond(Long.parseLong(atSec), nano));
                        }
                        return HistoryTarget.atTransaction(TransactionId.genesis());
                    }

                    private static OfflineOptions offlineOptions() throws Exception {
                        OfflineOptions.Builder builder = OfflineOptions.builder();
                        if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                            KeyPair pair = FixtureSigningKey.pair();
                            VerificationKey key = new VerificationKey(KEY_ID, pair.getPublic());
                            VerificationKeyProvider provider = () -> List.of(key);
                            builder = builder.verificationKeys(provider);
                        }
                        return builder.build();
                    }

                    private static Database openSigned(KeyPair signer, List<VerificationKey> trusted) {
                        DatabaseBuilder builder = Database.builder(directory);
                        if (mode != IntegrityMode.NONE) {
                            IntegrityConfig.Builder integrity = IntegrityConfig.builder().mode(mode);
                            if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                                SigningKey signing = new SigningKey(KEY_ID, signer.getPrivate(), signer.getPublic());
                                integrity = integrity.signer(() -> signing).verifier(() -> trusted);
                            }
                            builder = builder.integrity(integrity.build());
                        }
                        return builder.open();
                    }

                    private static SchemaDefinition personDefinition() {
                        return SchemaDefinition.builder(Person.class)
                                .classId(PERSON)
                                .field(FieldId.of(1), field(Person.class, "name"), Person::getName)
                                .field(FieldId.of(2), field(Person.class, "age"), Person::getAge)
                                .build();
                    }

                    private static SchemaDefinition linkDefinition() {
                        return SchemaDefinition.builder(Link.class)
                                .classId(LINK)
                                .field(FieldId.of(1), field(Link.class, "label"), Link::getLabel)
                                .field(FieldId.of(2), field(Link.class, "next"), Link::getNext)
                                .field(FieldId.of(3), field(Link.class, "friend"), Link::getFriend)
                                .build();
                    }

                    private static SchemaDefinition holderDefinition() {
                        return SchemaDefinition.builder(Holder.class)
                                .classId(HOLDER)
                                .field(FieldId.of(1), field(Holder.class, "people"), Holder::getPeople)
                                .field(FieldId.of(2), field(Holder.class, "byName"), Holder::getByName)
                                .build();
                    }

                    private static SchemaDefinition counterV1Definition() {
                        return SchemaDefinition.builder(CounterV1.class)
                                .classId(COUNTER)
                                .field(FieldId.of(1), field(CounterV1.class, "value"), CounterV1::getValue)
                                .build();
                    }

                    private static SchemaDefinition counterV2Definition() {
                        Conv conv = new Conv();
                        MigrationPath path = MigrationPath.builder(COUNTER, 1, 2).step(conv).build();
                        return SchemaDefinition.builder(CounterV2.class)
                                .classId(COUNTER)
                                .field(FieldId.of(1), field(CounterV2.class, "value"), CounterV2::getValue)
                                .migration(path)
                                .build();
                    }

                    private static SchemaDefinition typesDefinition() {
                        return SchemaDefinition.builder(Types.class)
                                .classId(TYPES)
                                .field(FieldId.of(1), field(Types.class, "flag"), Types::isFlag)
                                .field(FieldId.of(2), field(Types.class, "small"), Types::getSmall)
                                .field(FieldId.of(3), field(Types.class, "shr"), Types::getShr)
                                .field(FieldId.of(4), field(Types.class, "num"), Types::getNum)
                                .field(FieldId.of(5), field(Types.class, "big"), Types::getBig)
                                .field(FieldId.of(6), field(Types.class, "ratio"), Types::getRatio)
                                .field(FieldId.of(7), field(Types.class, "precise"), Types::getPrecise)
                                .field(FieldId.of(8), field(Types.class, "letter"), Types::getLetter)
                                .field(FieldId.of(9), field(Types.class, "text"), Types::getText)
                                .field(FieldId.of(10), field(Types.class, "decimal"), Types::getDecimal)
                                .field(FieldId.of(11), field(Types.class, "integer"), Types::getInteger)
                                .field(FieldId.of(12), field(Types.class, "uuid"), Types::getUuid)
                                .field(FieldId.of(13), field(Types.class, "blob"), Types::getBlob)
                                .field(FieldId.of(14), field(Types.class, "shade"), Types::getShade)
                                .field(FieldId.of(15), field(Types.class, "opened"), Types::getOpened)
                                .field(FieldId.of(16), field(Types.class, "length"), Types::getLength)
                                .field(FieldId.of(17), field(Types.class, "period"), Types::getPeriod)
                                .field(FieldId.of(18), field(Types.class, "date"), Types::getDate)
                                .field(FieldId.of(19), field(Types.class, "money"), Types::getMoney)
                                .adapter(Types::getMoney, new MoneyAdapter(1))
                                .field(FieldId.of(20), field(Types.class, "tags"), Types::getTags)
                                .field(FieldId.of(21), field(Types.class, "scores"), Types::getScores)
                                .field(FieldId.of(22), field(Types.class, "items"), Types::getItems)
                                .field(FieldId.of(23), field(Types.class, "maybe"), Types::getMaybe)
                                .field(FieldId.of(24), field(Types.class, "emptyOpt"), Types::getEmptyOpt)
                                .field(FieldId.of(25), field(Types.class, "numbers"), Types::getNumbers)
                                .build();
                    }

                    private static SchemaDefinition recDefinition() {
                        return SchemaDefinition.builder(Rec.class)
                                .classId(REC)
                                .field(FieldId.of(1), acc(Rec::name))
                                .field(FieldId.of(2), acc(Rec::age))
                                .build();
                    }

                    private static SchemaDefinition boomDefinition() {
                        return SchemaDefinition.builder(Boom.class)
                                .classId(BOOM)
                                .field(FieldId.of(1), field(Boom.class, "label"), Boom::getLabel)
                                .build();
                    }

                    private static Field field(Class<?> owner, String name) {
                        try {
                            return owner.getDeclaredField(name);
                        } catch (NoSuchFieldException exception) {
                            throw new IllegalStateException("Missing fixture field " + name, exception);
                        }
                    }

                    private static AutoCloseable installCheckpointControl() throws Exception {
                        Class<?> type = Class.forName("org.ozim.db.test.support.storage.EngineCheckpointControl");
                        return (AutoCloseable) type.getMethod("install", long.class).invoke(null, 1000L);
                    }

                    private static void requestCheckpoint(AutoCloseable control) throws Exception {
                        control.getClass().getMethod("requestAndAwait").invoke(control);
                    }

                    private static List<Oid> sorted(java.util.Collection<Oid> oids) {
                        List<Oid> list = new ArrayList<>(oids);
                        list.sort(null);
                        return list;
                    }

                    private static String hex(byte[] bytes) {
                        StringBuilder text = new StringBuilder(bytes.length * 2);
                        for (byte value : bytes) {
                            text.append(String.format("%02x", value & 0xFF));
                        }
                        return text.toString();
                    }

                    private static void print(String key, Object value) {
                        System.out.println(key + "=" + value);
                    }
                }
                """;
    }
}
