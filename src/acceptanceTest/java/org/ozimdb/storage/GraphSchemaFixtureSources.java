package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the Graph/Schema engine fixture of ticket 12.
 *
 * <p>The fixture is a plain class-path consumer of the public API. It registers
 * temporal, inherited, container, reference, cycle, and adapter shapes,
 * persists and rehydrates them across commit/close/reopen, and prints the
 * contract-level observations its acceptance suite pins.</p>
 */
final class GraphSchemaFixtureSources {

    private GraphSchemaFixtureSources() {
    }

    static String eventClass() {
        return """
                package org.ozimdb.test.graphschema;

                import java.time.Duration;
                import java.time.Instant;
                import java.time.LocalDate;
                import java.time.OffsetTime;
                import java.time.Period;
                import java.time.ZoneId;
                import java.time.ZonedDateTime;

                public final class Event {

                    private Instant at;
                    private LocalDate day;
                    private Duration span;
                    private Period cadence;
                    private ZoneId zone;
                    private OffsetTime localOpen;
                    private ZonedDateTime zoned;

                    public Event() {
                    }

                    public Instant getAt() {
                        return at;
                    }

                    public void setAt(Instant at) {
                        this.at = at;
                    }

                    public LocalDate getDay() {
                        return day;
                    }

                    public void setDay(LocalDate day) {
                        this.day = day;
                    }

                    public Duration getSpan() {
                        return span;
                    }

                    public void setSpan(Duration span) {
                        this.span = span;
                    }

                    public Period getCadence() {
                        return cadence;
                    }

                    public void setCadence(Period cadence) {
                        this.cadence = cadence;
                    }

                    public ZoneId getZone() {
                        return zone;
                    }

                    public void setZone(ZoneId zone) {
                        this.zone = zone;
                    }

                    public OffsetTime getLocalOpen() {
                        return localOpen;
                    }

                    public void setLocalOpen(OffsetTime localOpen) {
                        this.localOpen = localOpen;
                    }

                    public ZonedDateTime getZoned() {
                        return zoned;
                    }

                    public void setZoned(ZonedDateTime zoned) {
                        this.zoned = zoned;
                    }
                }
                """;
    }

    static String namedClass() {
        return """
                package org.ozimdb.test.graphschema;

                public abstract class Named {

                    private String name;

                    public Named() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }
                }
                """;
    }

    static String employeeClass() {
        return """
                package org.ozimdb.test.graphschema;

                public final class Employee extends Named {

                    private int salary;

                    public Employee() {
                    }

                    public int getSalary() {
                        return salary;
                    }

                    public void setSalary(int salary) {
                        this.salary = salary;
                    }
                }
                """;
    }

    static String addressClass() {
        return """
                package org.ozimdb.test.graphschema;

                public final class Address {

                    private String city;

                    public Address() {
                    }

                    public Address(String city) {
                        this.city = city;
                    }

                    public String getCity() {
                        return city;
                    }

                    public void setCity(String city) {
                        this.city = city;
                    }
                }
                """;
    }

    static String documentClass() {
        return """
                package org.ozimdb.test.graphschema;

                import java.util.List;
                import java.util.Map;
                import java.util.Optional;

                public final class Document {

                    private String title;
                    private List<String> tags;
                    private Map<String, Integer> scores;
                    private Optional<String> subtitle;
                    private Address address;
                    private List<Address> previous;

                    public Document() {
                    }

                    public String getTitle() {
                        return title;
                    }

                    public void setTitle(String title) {
                        this.title = title;
                    }

                    public List<String> getTags() {
                        return tags;
                    }

                    public void setTags(List<String> tags) {
                        this.tags = tags;
                    }

                    public Map<String, Integer> getScores() {
                        return scores;
                    }

                    public void setScores(Map<String, Integer> scores) {
                        this.scores = scores;
                    }

                    public Optional<String> getSubtitle() {
                        return subtitle;
                    }

                    public void setSubtitle(Optional<String> subtitle) {
                        this.subtitle = subtitle;
                    }

                    public Address getAddress() {
                        return address;
                    }

                    public void setAddress(Address address) {
                        this.address = address;
                    }

                    public List<Address> getPrevious() {
                        return previous;
                    }

                    public void setPrevious(List<Address> previous) {
                        this.previous = previous;
                    }
                }
                """;
    }

    static String nodeClass() {
        return """
                package org.ozimdb.test.graphschema;

                public final class Node {

                    private String label;
                    private Node next;

                    public Node() {
                    }

                    public Node(String label) {
                        this.label = label;
                    }

                    public String getLabel() {
                        return label;
                    }

                    public void setLabel(String label) {
                        this.label = label;
                    }

                    public Node getNext() {
                        return next;
                    }

                    public void setNext(Node next) {
                        this.next = next;
                    }
                }
                """;
    }

    static String tokenClass() {
        return """
                package org.ozimdb.test.graphschema;

                public final class Token {

                    private String text;

                    public Token() {
                    }

                    public Token(String text) {
                        this.text = text;
                    }

                    public String getText() {
                        return text;
                    }

                    public void setText(String text) {
                        this.text = text;
                    }
                }
                """;
    }

    static String priceClass() {
        return """
                package org.ozimdb.test.graphschema;

                public final class Price {

                    private String amount;

                    public Price() {
                    }

                    public Price(String amount) {
                        this.amount = amount;
                    }

                    public String getAmount() {
                        return amount;
                    }

                    public void setAmount(String amount) {
                        this.amount = amount;
                    }
                }
                """;
    }

    static String vaultClass() {
        return """
                package org.ozimdb.test.graphschema;

                public final class Vault {

                    private Token token;
                    private String label;

                    public Vault() {
                    }

                    public Token getToken() {
                        return token;
                    }

                    public void setToken(Token token) {
                        this.token = token;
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

    static String invoiceClass() {
        return """
                package org.ozimdb.test.graphschema;

                public final class Invoice {

                    private Price price;

                    public Invoice() {
                    }

                    public Price getPrice() {
                        return price;
                    }

                    public void setPrice(Price price) {
                        this.price = price;
                    }
                }
                """;
    }

    static String orphanClass() {
        return """
                package org.ozimdb.test.graphschema;

                public final class Orphan {

                    private Address address;

                    public Orphan() {
                    }

                    public Address getAddress() {
                        return address;
                    }

                    public void setAddress(Address address) {
                        this.address = address;
                    }
                }
                """;
    }

    static String badMapClass() {
        return """
                package org.ozimdb.test.graphschema;

                import java.util.Map;

                public final class BadMap {

                    public enum ModeA { X }

                    public enum ModeB { Y }

                    private Map<ModeA, ModeB> weird;

                    public BadMap() {
                    }

                    public Map<ModeA, ModeB> getWeird() {
                        return weird;
                    }

                    public void setWeird(Map<ModeA, ModeB> weird) {
                        this.weird = weird;
                    }
                }
                """;
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.graphschema;

                import java.lang.reflect.Field;
                import java.nio.charset.StandardCharsets;
                import java.nio.file.Path;
                import java.security.KeyPair;
                import java.security.KeyPairGenerator;
                import java.time.Duration;
                import java.time.Instant;
                import java.time.LocalDate;
                import java.time.LocalDateTime;
                import java.time.LocalTime;
                import java.time.OffsetTime;
                import java.time.Period;
                import java.time.ZoneId;
                import java.time.ZoneOffset;
                import java.time.ZonedDateTime;
                import java.util.HashMap;
                import java.util.LinkedHashMap;
                import java.util.List;
                import java.util.Map;
                import java.util.Optional;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.DatabaseBuilder;
                import org.ozim.db.api.Oid;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.adapter.AdapterId;
                import org.ozim.db.api.adapter.TypeAdapter;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.integrity.IntegrityConfig;
                import org.ozim.db.api.integrity.IntegrityMode;
                import org.ozim.db.api.integrity.KeyId;
                import org.ozim.db.api.integrity.SigningKey;
                import org.ozim.db.api.integrity.VerificationKey;
                import org.ozim.db.api.query.FieldAccessor;
                import org.ozim.db.api.schema.ClassId;
                import org.ozim.db.api.schema.IRValue;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.api.schema.SchemaDescriptor;
                import org.ozim.db.api.schema.SchemaRegistration;
                import org.ozim.db.api.schema.SchemaType;

                public final class GraphMain {

                    private static final KeyId KEY_ID = KeyId.of("graph-key");

                    private static Path directory;
                    private static KeyPair keyPair;
                    private static final Map<String, String> options = new HashMap<>();

                    private GraphMain() {
                    }

                    public static void main(String[] args) {
                        directory = Path.of(args[0]);
                        for (int index = 1; index < args.length; index++) {
                            int equals = args[index].indexOf('=');
                            if (equals > 0) {
                                options.put(args[index].substring(0, equals), args[index].substring(equals + 1));
                            }
                        }
                        print("mode.name", options.getOrDefault("mode", "NONE"));
                        String scenario = options.getOrDefault("scenario", "temporal");
                        try {
                            switch (scenario) {
                                case "temporal" -> temporal();
                                case "superclass" -> superclass();
                                case "graph" -> graph();
                                case "cycle" -> cycle();
                                case "adapters" -> adapters();
                                case "errors" -> errors();
                                case "snapshot" -> snapshot();
                                default -> throw new IllegalArgumentException("Unknown scenario " + scenario);
                            }
                            print("scenario.ok", "true");
                        } catch (RuntimeException failure) {
                            print("scenario.ok", "false");
                            print("scenario.failure", failure);
                            throw failure;
                        }
                    }

                    private static Event sampleEvent() {
                        Event event = new Event();
                        event.setAt(Instant.parse("2024-01-02T03:04:05Z"));
                        event.setDay(LocalDate.of(2024, 2, 29));
                        event.setSpan(Duration.ofHours(48));
                        event.setCadence(Period.of(1, 2, 3));
                        event.setZone(ZoneId.of("Europe/Paris"));
                        event.setLocalOpen(OffsetTime.of(LocalTime.of(9, 30), ZoneOffset.ofHours(2)));
                        event.setZoned(ZonedDateTime.ofStrict(
                                LocalDateTime.of(2024, 6, 1, 12, 0),
                                ZoneOffset.ofHours(2), ZoneId.of("Europe/Paris")));
                        return event;
                    }

                    private static void temporal() {
                        Oid[] oid = new Oid[1];
                        ClassId[] eventClass = new ClassId[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                eventClass[0] = tx.schemas().register(eventDefinition()).classId(Event.class);
                                oid[0] = tx.persist(sampleEvent());
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); org.ozim.db.api.ReadTransaction read = session.read()) {
                                print("temporal.descriptor.types",
                                        joinTypes(read.schemas().descriptor(eventClass[0], 1)));
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(eventDefinition());
                                Event loaded = tx.get(oid[0], Event.class);
                                print("temporal.at", loaded.getAt());
                                print("temporal.day", loaded.getDay());
                                print("temporal.span", loaded.getSpan());
                                print("temporal.cadence", loaded.getCadence());
                                print("temporal.zone", loaded.getZone().getId());
                                print("temporal.localOpen", loaded.getLocalOpen());
                                print("temporal.zoned", loaded.getZoned());
                                tx.rollback();
                            }
                        }
                    }

                    private static String joinTypes(SchemaDescriptor descriptor) {
                        StringBuilder types = new StringBuilder();
                        descriptor.fields().forEach(field -> {
                            if (types.length() > 0) {
                                types.append(',');
                            }
                            types.append(field.type());
                        });
                        return types.toString();
                    }

                    private static void superclass() {
                        Oid[] oid = new Oid[1];
                        ClassId[] employeeClass = new ClassId[1];
                        ClassId[] namedClass = new ClassId[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                SchemaRegistration registration =
                                        tx.schemas().register(employeeDefinition(), namedDefinition());
                                employeeClass[0] = registration.classId(Employee.class);
                                namedClass[0] = registration.classId(Named.class);
                                Employee employee = new Employee();
                                employee.setName("Ada");
                                employee.setSalary(42);
                                oid[0] = tx.persist(employee);
                                print("superclass.employee.classId", registration.classId(Employee.class));
                                print("superclass.named.classId", registration.classId(Named.class));
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); org.ozim.db.api.ReadTransaction read = session.read()) {
                                SchemaDescriptor descriptor = read.schemas().descriptor(employeeClass[0], 1);
                                print("superclass.descriptor.superclass.present",
                                        descriptor.superclassClassId() != null);
                                print("superclass.descriptor.superclass.isNamed",
                                        namedClass[0].equals(descriptor.superclassClassId()));
                                print("superclass.descriptor.fields", descriptor.fields().size());
                                StringBuilder names = new StringBuilder();
                                descriptor.fields().forEach(field -> {
                                    if (names.length() > 0) {
                                        names.append(',');
                                    }
                                    names.append(field.name());
                                });
                                print("superclass.descriptor.fieldnames", names);
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(employeeDefinition(), namedDefinition());
                                Employee loaded = tx.get(oid[0], Employee.class);
                                print("superclass.loaded", loaded.getName() + "|" + loaded.getSalary());
                                tx.rollback();
                            }
                        }
                    }

                    private static void graph() {
                        Oid[] oid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(documentDefinition(), addressDefinition());
                                Address shared = new Address("Paris");
                                Address other = new Address("Lyon");
                                Document document = new Document();
                                document.setTitle("Report");
                                document.setTags(List.of("b", "a"));
                                Map<String, Integer> scores = new LinkedHashMap<>();
                                scores.put("math", 9);
                                scores.put("art", 7);
                                document.setScores(scores);
                                document.setSubtitle(Optional.of("Q1"));
                                document.setAddress(shared);
                                document.setPrevious(List.of(shared, other));
                                oid[0] = tx.persist(document);
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(documentDefinition(), addressDefinition());
                                Document loaded = tx.get(oid[0], Document.class);
                                print("graph.title", loaded.getTitle());
                                print("graph.tags", String.join(",", loaded.getTags()));
                                StringBuilder scores = new StringBuilder();
                                loaded.getScores().forEach((key, value) -> {
                                    if (scores.length() > 0) {
                                        scores.append(',');
                                    }
                                    scores.append(key).append('=').append(value);
                                });
                                print("graph.scores", scores);
                                print("graph.subtitle", loaded.getSubtitle().orElse("absent"));
                                print("graph.address", loaded.getAddress().getCity());
                                print("graph.previous.size", loaded.getPrevious().size());
                                print("graph.previous.cities",
                                        loaded.getPrevious().get(0).getCity() + ","
                                                + loaded.getPrevious().get(1).getCity());
                                print("graph.sharedIsPrevious0", loaded.getAddress() == loaded.getPrevious().get(0));
                                tx.rollback();
                            }
                        }
                    }

                    private static void cycle() {
                        Oid[] oid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(nodeDefinition());
                                Node first = new Node("A");
                                Node second = new Node("B");
                                first.setNext(second);
                                second.setNext(first);
                                oid[0] = tx.persist(first);
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(nodeDefinition());
                                Node loaded = tx.get(oid[0], Node.class);
                                print("cycle.first", loaded.getLabel());
                                print("cycle.second", loaded.getNext().getLabel());
                                print("cycle.closes", loaded.getNext().getNext() == loaded);
                                tx.rollback();
                            }
                        }
                    }

                    private static void adapters() {
                        Oid[] vaultOid = new Oid[1];
                        Oid[] invoiceOid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(vaultDefinition(), invoiceDefinition());
                                Vault vault = new Vault();
                                vault.setToken(new Token("s3cr3t"));
                                vault.setLabel("main");
                                vaultOid[0] = tx.persist(vault);
                                Invoice invoice = new Invoice();
                                invoice.setPrice(new Price("EUR 12.50"));
                                invoiceOid[0] = tx.persist(invoice);
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(vaultDefinition(), invoiceDefinition());
                                print("adapters.token", tx.get(vaultOid[0], Vault.class).getToken().getText());
                                print("adapters.price", tx.get(invoiceOid[0], Invoice.class).getPrice().getAmount());
                                tx.rollback();
                            }
                        }
                    }

                    private static void snapshot() {
                        Oid[] addressOid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(addressDefinition());
                                addressOid[0] = tx.persist(new Address("Paris"));
                                tx.commit();
                            }
                            Session firstSession = database.session();
                            org.ozim.db.api.ReadTransaction first = firstSession.read();
                            print("snapshot.before.classes", first.schemas().classes().size());
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(documentDefinition(), addressDefinition());
                                tx.commit();
                            }
                            print("snapshot.old.classes", first.schemas().classes().size());
                            print("snapshot.old.address", first.get(addressOid[0], Address.class).getCity());
                            first.close();
                            firstSession.close();
                            try (Session session = database.session();
                                    org.ozim.db.api.ReadTransaction read = session.read()) {
                                print("snapshot.after.classes", read.schemas().classes().size());
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(addressDefinition());
                                expect("snapshot.reregisterEmpty", tx::commit);
                                tx.close();
                            }
                        }
                    }

                    private static void errors() {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("errors.superclassMissing",
                                        () -> tx.schemas().register(employeeDefinition()));
                                expect("errors.referenceMissing",
                                        () -> tx.schemas().register(orphanDefinition()));
                                expect("errors.twoEnumVocabularies",
                                        () -> tx.schemas().register(badMapDefinition()));
                                expect("errors.adapterDeclaredReference",
                                        () -> tx.schemas().register(vaultBadDeclaredDefinition()));
                                expect("errors.adapterDeclaredPrimitiveComponent",
                                        () -> tx.schemas().register(vaultBadPrimitiveDefinition()));
                                expect("errors.adapterDeclaredOidReference",
                                        () -> tx.schemas().register(vaultBadOidDefinition()));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(vaultBadOutputDefinition());
                                Vault vault = new Vault();
                                vault.setToken(new Token("x"));
                                vault.setLabel("label");
                                expect("errors.adapterWrongOutput", () -> tx.persist(vault));
                                tx.close();
                            }
                        }
                    }

                    private static SchemaDefinition eventDefinition() {
                        return SchemaDefinition.builder(Event.class)
                                .field(field(Event.class, "at"), Event::getAt)
                                .field(field(Event.class, "day"), Event::getDay)
                                .field(field(Event.class, "span"), Event::getSpan)
                                .field(field(Event.class, "cadence"), Event::getCadence)
                                .field(field(Event.class, "zone"), Event::getZone)
                                .field(field(Event.class, "localOpen"), Event::getLocalOpen)
                                .field(field(Event.class, "zoned"), Event::getZoned)
                                .build();
                    }

                    private static SchemaDefinition namedDefinition() {
                        return SchemaDefinition.builder(Named.class)
                                .field(field(Named.class, "name"), Named::getName)
                                .build();
                    }

                    private static SchemaDefinition employeeDefinition() {
                        return SchemaDefinition.builder(Employee.class)
                                .field(field(Employee.class, "salary"), Employee::getSalary)
                                .build();
                    }

                    private static SchemaDefinition addressDefinition() {
                        return SchemaDefinition.builder(Address.class)
                                .field(field(Address.class, "city"), Address::getCity)
                                .build();
                    }

                    private static SchemaDefinition documentDefinition() {
                        return SchemaDefinition.builder(Document.class)
                                .field(field(Document.class, "title"), Document::getTitle)
                                .field(field(Document.class, "tags"), Document::getTags)
                                .field(field(Document.class, "scores"), Document::getScores)
                                .field(field(Document.class, "subtitle"), Document::getSubtitle)
                                .field(field(Document.class, "address"), Document::getAddress)
                                .field(field(Document.class, "previous"), Document::getPrevious)
                                .build();
                    }

                    private static SchemaDefinition nodeDefinition() {
                        return SchemaDefinition.builder(Node.class)
                                .field(field(Node.class, "label"), Node::getLabel)
                                .field(field(Node.class, "next"), Node::getNext)
                                .build();
                    }

                    private static SchemaDefinition orphanDefinition() {
                        return SchemaDefinition.builder(Orphan.class)
                                .field(field(Orphan.class, "address"), Orphan::getAddress)
                                .build();
                    }

                    private static SchemaDefinition badMapDefinition() {
                        return SchemaDefinition.builder(BadMap.class)
                                .field(field(BadMap.class, "weird"), BadMap::getWeird)
                                .build();
                    }

                    private static SchemaDefinition vaultDefinition() {
                        FieldAccessor<Vault, Token> token = Vault::getToken;
                        return SchemaDefinition.builder(Vault.class)
                                .field(field(Vault.class, "token"), token)
                                .field(field(Vault.class, "label"), Vault::getLabel)
                                .adapter(token, new TokenAdapter())
                                .build();
                    }

                    private static SchemaDefinition vaultBadOutputDefinition() {
                        FieldAccessor<Vault, Token> token = Vault::getToken;
                        return SchemaDefinition.builder(Vault.class)
                                .field(field(Vault.class, "token"), token)
                                .field(field(Vault.class, "label"), Vault::getLabel)
                                .adapter(token, new TokenAdapter(true))
                                .build();
                    }

                    private static SchemaDefinition vaultBadDeclaredDefinition() {
                        FieldAccessor<Vault, Token> token = Vault::getToken;
                        return SchemaDefinition.builder(Vault.class)
                                .field(field(Vault.class, "token"), token)
                                .field(field(Vault.class, "label"), Vault::getLabel)
                                .adapter(token, new TokenAdapter(false, 1))
                                .build();
                    }

                    private static SchemaDefinition vaultBadPrimitiveDefinition() {
                        FieldAccessor<Vault, Token> token = Vault::getToken;
                        return SchemaDefinition.builder(Vault.class)
                                .field(field(Vault.class, "token"), token)
                                .field(field(Vault.class, "label"), Vault::getLabel)
                                .adapter(token, new TokenAdapter(false, 2))
                                .build();
                    }

                    private static SchemaDefinition vaultBadOidDefinition() {
                        FieldAccessor<Vault, Token> token = Vault::getToken;
                        return SchemaDefinition.builder(Vault.class)
                                .field(field(Vault.class, "token"), token)
                                .field(field(Vault.class, "label"), Vault::getLabel)
                                .adapter(token, new TokenAdapter(false, 3))
                                .build();
                    }

                    private static SchemaDefinition invoiceDefinition() {
                        FieldAccessor<Invoice, Price> price = Invoice::getPrice;
                        return SchemaDefinition.builder(Invoice.class)
                                .field(field(Invoice.class, "price"), price)
                                .adapter(price, new PriceAdapter())
                                .build();
                    }

                    private static Field field(Class<?> owner, String name) {
                        try {
                            return owner.getDeclaredField(name);
                        } catch (NoSuchFieldException exception) {
                            throw new IllegalStateException("Missing fixture field " + name, exception);
                        }
                    }

                    private static void expect(String key, Runnable action) {
                        try {
                            action.run();
                            print(key, "none");
                        } catch (OzimdbException exception) {
                            print(key, exception.code());
                        }
                    }

                    private static void print(String key, Object value) {
                        System.out.println(key + "=" + value);
                    }

                    private static Database open() {
                        return configuredBuilder().open();
                    }

                    private static DatabaseBuilder configuredBuilder() {
                        DatabaseBuilder builder = Database.builder(directory);
                        IntegrityMode mode = IntegrityMode.valueOf(options.getOrDefault("mode", "NONE"));
                        if (mode == IntegrityMode.NONE) {
                            return builder;
                        }
                        IntegrityConfig.Builder integrity = IntegrityConfig.builder().mode(mode);
                        if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                            if (keyPair == null) {
                                try {
                                    keyPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
                                } catch (Exception exception) {
                                    throw new IllegalStateException("Ed25519 is unavailable", exception);
                                }
                            }
                            SigningKey signing = new SigningKey(KEY_ID, keyPair.getPrivate(), keyPair.getPublic());
                            VerificationKey verification = new VerificationKey(KEY_ID, keyPair.getPublic());
                            integrity = integrity.signer(() -> signing).verifier(() -> List.of(verification));
                        }
                        return builder.integrity(integrity.build());
                    }

                    public static final class TokenAdapter implements TypeAdapter<Token> {

                        private final boolean wrongOutput;
                        private final int declaredKind;

                        public TokenAdapter() {
                            this(false, 0);
                        }

                        public TokenAdapter(boolean wrongOutput) {
                            this(wrongOutput, 0);
                        }

                        public TokenAdapter(boolean wrongOutput, int declaredKind) {
                            this.wrongOutput = wrongOutput;
                            this.declaredKind = declaredKind;
                        }

                        @Override
                        public AdapterId id() {
                            return AdapterId.of("test-token");
                        }

                        @Override
                        public int version() {
                            return 2;
                        }

                        @Override
                        public SchemaType schemaType() {
                            return switch (declaredKind) {
                                case 1 -> new SchemaType.ReferenceType(ClassId.of(99));
                                case 2 -> new SchemaType.ListType(SchemaType.PrimitiveType.INT);
                                case 3 -> SchemaType.SimpleType.OID_REFERENCE;
                                default -> SchemaType.SimpleType.OPAQUE;
                            };
                        }

                        @Override
                        public IRValue encode(Token value) {
                            if (wrongOutput) {
                                return new IRValue.StringValue(value.getText());
                            }
                            return new IRValue.OpaqueValue(id(), version(),
                                    value.getText().getBytes(StandardCharsets.UTF_8));
                        }

                        @Override
                        public Token decode(IRValue value) {
                            IRValue.OpaqueValue opaque = (IRValue.OpaqueValue) value;
                            return new Token(new String(opaque.value(), StandardCharsets.UTF_8));
                        }
                    }

                    public static final class PriceAdapter implements TypeAdapter<Price> {

                        @Override
                        public AdapterId id() {
                            return AdapterId.of("test-price");
                        }

                        @Override
                        public int version() {
                            return 1;
                        }

                        @Override
                        public SchemaType schemaType() {
                            return SchemaType.SimpleType.STRING;
                        }

                        @Override
                        public IRValue encode(Price value) {
                            return new IRValue.StringValue(value.getAmount());
                        }

                        @Override
                        public Price decode(IRValue value) {
                            return new Price(((IRValue.StringValue) value).value());
                        }
                    }
                }
                """;
    }

    static Map<String, String> sources() {
        Map<String, String> sources = new java.util.HashMap<>();
        sources.put("org/ozimdb/test/graphschema/Event.java", eventClass());
        sources.put("org/ozimdb/test/graphschema/Named.java", namedClass());
        sources.put("org/ozimdb/test/graphschema/Employee.java", employeeClass());
        sources.put("org/ozimdb/test/graphschema/Address.java", addressClass());
        sources.put("org/ozimdb/test/graphschema/Document.java", documentClass());
        sources.put("org/ozimdb/test/graphschema/Node.java", nodeClass());
        sources.put("org/ozimdb/test/graphschema/Token.java", tokenClass());
        sources.put("org/ozimdb/test/graphschema/Price.java", priceClass());
        sources.put("org/ozimdb/test/graphschema/Vault.java", vaultClass());
        sources.put("org/ozimdb/test/graphschema/Invoice.java", invoiceClass());
        sources.put("org/ozimdb/test/graphschema/Orphan.java", orphanClass());
        sources.put("org/ozimdb/test/graphschema/BadMap.java", badMapClass());
        sources.put("org/ozimdb/test/graphschema/GraphMain.java", mainClass());
        return sources;
    }
}
