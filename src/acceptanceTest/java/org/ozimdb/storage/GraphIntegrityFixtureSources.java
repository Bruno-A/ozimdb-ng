package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the graph-integrity engine fixture of ticket 14.
 *
 * <p>The fixture is a plain class-path consumer of the public API. It
 * registers container, cycle, attachment, identity, update, and delete
 * shapes, drives them through the real engine across commit/close/reopen,
 * and prints the contract-level observations its acceptance suite pins.</p>
 */
final class GraphIntegrityFixtureSources {

    private GraphIntegrityFixtureSources() {
    }

    static String childClass() {
        return """
                package org.ozimdb.test.graphintegrity;

                import java.util.Objects;

                public final class Child {

                    public static volatile boolean collapseEquality;

                    private String name;

                    public Child() {
                    }

                    public Child(String name) {
                        this.name = name;
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    @Override
                    public boolean equals(Object other) {
                        if (this == other) {
                            return true;
                        }
                        if (!(other instanceof Child child)) {
                            return false;
                        }
                        if (collapseEquality) {
                            return true;
                        }
                        return Objects.equals(name, child.name);
                    }

                    @Override
                    public int hashCode() {
                        return collapseEquality ? 1 : Objects.hashCode(name);
                    }
                }
                """;
    }

    static String holderClass() {
        return """
                package org.ozimdb.test.graphintegrity;

                import java.util.List;
                import java.util.Map;
                import java.util.Optional;
                import java.util.Set;

                public final class Holder {

                    private String name;
                    private Child direct;
                    private List<Child> list;
                    private Set<Child> set;
                    private Map<String, Child> byName;
                    private Map<Child, String> byChild;
                    private Child[] array;
                    private Optional<Child> opt;
                    private List<String> tags;
                    private Set<String> tagSet;
                    private Map<String, Integer> scores;
                    private Map<String[], String> arrayKeys;
                    private String[][] matrix;
                    private int[] numbers;

                    public Holder() {
                    }

                    public String getName() { return name; }
                    public void setName(String name) { this.name = name; }
                    public Child getDirect() { return direct; }
                    public void setDirect(Child direct) { this.direct = direct; }
                    public List<Child> getList() { return list; }
                    public void setList(List<Child> list) { this.list = list; }
                    public Set<Child> getSet() { return set; }
                    public void setSet(Set<Child> set) { this.set = set; }
                    public Map<String, Child> getByName() { return byName; }
                    public void setByName(Map<String, Child> byName) { this.byName = byName; }
                    public Map<Child, String> getByChild() { return byChild; }
                    public void setByChild(Map<Child, String> byChild) { this.byChild = byChild; }
                    public Child[] getArray() { return array; }
                    public void setArray(Child[] array) { this.array = array; }
                    public Optional<Child> getOpt() { return opt; }
                    public void setOpt(Optional<Child> opt) { this.opt = opt; }
                    public List<String> getTags() { return tags; }
                    public void setTags(List<String> tags) { this.tags = tags; }
                    public Set<String> getTagSet() { return tagSet; }
                    public void setTagSet(Set<String> tagSet) { this.tagSet = tagSet; }
                    public Map<String, Integer> getScores() { return scores; }
                    public void setScores(Map<String, Integer> scores) { this.scores = scores; }
                    public Map<String[], String> getArrayKeys() { return arrayKeys; }
                    public void setArrayKeys(Map<String[], String> arrayKeys) { this.arrayKeys = arrayKeys; }
                    public String[][] getMatrix() { return matrix; }
                    public void setMatrix(String[][] matrix) { this.matrix = matrix; }
                    public int[] getNumbers() { return numbers; }
                    public void setNumbers(int[] numbers) { this.numbers = numbers; }
                }
                """;
    }

    static String loopClass() {
        return """
                package org.ozimdb.test.graphintegrity;

                import java.util.List;
                import java.util.Map;
                import java.util.Optional;

                public final class Loop {

                    private String name;
                    private Loop next;
                    private List<Loop> kids;
                    private Map<String, Loop> byName;
                    private Map<Loop, String> byLoop;
                    private Loop[] array;
                    private Optional<Loop> opt;
                    private Mixed mixed;

                    public Loop() {
                    }

                    public String getName() { return name; }
                    public void setName(String name) { this.name = name; }
                    public Loop getNext() { return next; }
                    public void setNext(Loop next) { this.next = next; }
                    public List<Loop> getKids() { return kids; }
                    public void setKids(List<Loop> kids) { this.kids = kids; }
                    public Map<String, Loop> getByName() { return byName; }
                    public void setByName(Map<String, Loop> byName) { this.byName = byName; }
                    public Map<Loop, String> getByLoop() { return byLoop; }
                    public void setByLoop(Map<Loop, String> byLoop) { this.byLoop = byLoop; }
                    public Loop[] getArray() { return array; }
                    public void setArray(Loop[] array) { this.array = array; }
                    public Optional<Loop> getOpt() { return opt; }
                    public void setOpt(Optional<Loop> opt) { this.opt = opt; }
                    public Mixed getMixed() { return mixed; }
                    public void setMixed(Mixed mixed) { this.mixed = mixed; }
                }
                """;
    }

    static String childSetClass() {
        return """
                package org.ozimdb.test.graphintegrity;

                import java.util.Set;

                public record ChildSet(Set<Child> children) {
                }
                """;
    }

    static String mixedClass() {
        return """
                package org.ozimdb.test.graphintegrity;

                public record Mixed(String name, Loop loop) {
                }
                """;
    }

    static String recAClass() {
        return """
                package org.ozimdb.test.graphintegrity;

                import java.util.List;

                public record RecA(String name, List<RecB> bs) {
                }
                """;
    }

    static String recBClass() {
        return """
                package org.ozimdb.test.graphintegrity;

                import java.util.List;

                public record RecB(String name, List<RecA> as) {
                }
                """;
    }

    static String recListClass() {
        return """
                package org.ozimdb.test.graphintegrity;

                import java.util.List;

                public record RecList(String name, List<RecList> kids) {
                }
                """;
    }

    static String hubClass() {
        return """
                package org.ozimdb.test.graphintegrity;

                public final class Hub {

                    private String name;
                    private RecA a;

                    public Hub() {
                    }

                    public String getName() { return name; }
                    public void setName(String name) { this.name = name; }
                    public RecA getA() { return a; }
                    public void setA(RecA a) { this.a = a; }
                }
                """;
    }

    static String boxClass() {
        return """
                package org.ozimdb.test.graphintegrity;

                import java.util.List;

                public final class Box {

                    private List<List<String>> nested;

                    public Box() {
                    }

                    public List<List<String>> getNested() { return nested; }
                    public void setNested(List<List<String>> nested) { this.nested = nested; }
                }
                """;
    }

    static String brokenSetClass() {
        return """
                package org.ozimdb.test.graphintegrity;

                import java.util.ArrayList;
                import java.util.Collection;
                import java.util.Iterator;
                import java.util.List;
                import java.util.Set;

                public final class BrokenSet implements Set<Child> {

                    private final BackingList backing = new BackingList();

                    private static final class BackingList {
                        private final List<Child> items = new ArrayList<>();
                    }

                    public BrokenSet() {
                    }

                    @Override
                    public int size() { return backing.items.size(); }

                    @Override
                    public boolean isEmpty() { return backing.items.isEmpty(); }

                    @Override
                    public boolean contains(Object other) { return backing.items.contains(other); }

                    @Override
                    public Iterator<Child> iterator() { return backing.items.iterator(); }

                    @Override
                    public Object[] toArray() { return backing.items.toArray(); }

                    @Override
                    @SuppressWarnings("unchecked")
                    public <T> T[] toArray(T[] values) { return backing.items.toArray(values); }

                    @Override
                    public boolean add(Child child) { return backing.items.add(child); }

                    @Override
                    public boolean remove(Object other) { return backing.items.remove(other); }

                    @Override
                    public boolean containsAll(Collection<?> others) { return backing.items.containsAll(others); }

                    @Override
                    public boolean addAll(Collection<? extends Child> others) { return backing.items.addAll(others); }

                    @Override
                    public boolean retainAll(Collection<?> others) { return backing.items.retainAll(others); }

                    @Override
                    public boolean removeAll(Collection<?> others) { return backing.items.removeAll(others); }

                    @Override
                    public void clear() { backing.items.clear(); }
                }
                """;
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.graphintegrity;

                import java.lang.reflect.Field;
                import java.nio.file.Path;
                import java.security.KeyPair;
                import java.security.KeyPairGenerator;
                import java.util.ArrayList;
                import java.util.Arrays;
                import java.util.HashMap;
                import java.util.LinkedHashMap;
                import java.util.LinkedHashSet;
                import java.util.List;
                import java.util.Map;
                import java.util.Optional;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.DatabaseBuilder;
                import org.ozim.db.api.Oid;
                import org.ozim.db.api.ReadTransaction;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.integrity.IntegrityConfig;
                import org.ozim.db.api.integrity.IntegrityMode;
                import org.ozim.db.api.integrity.KeyId;
                import org.ozim.db.api.integrity.SigningKey;
                import org.ozim.db.api.integrity.VerificationKey;
                import org.ozim.db.api.schema.SchemaDefinition;

                public final class GraphIntegrityMain {

                    private static final KeyId KEY_ID = KeyId.of("graph-integrity-key");

                    private static Path directory;
                    private static KeyPair keyPair;
                    private static final Map<String, String> options = new HashMap<>();

                    private GraphIntegrityMain() {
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
                        String scenario = options.getOrDefault("scenario", "containers");
                        try {
                            switch (scenario) {
                                case "containers" -> containers();
                                case "containererrors" -> containerErrors();
                                case "cycles" -> cycles();
                                case "attachment" -> attachment();
                                case "identity" -> identity();
                                case "update" -> update();
                                case "delete" -> deleteScenario();
                                case "collapse" -> collapse();
                                case "recordset" -> recordSet();
                                default -> throw new IllegalArgumentException("Unknown scenario " + scenario);
                            }
                            print("scenario.ok", "true");
                        } catch (RuntimeException failure) {
                            print("scenario.ok", "false");
                            print("scenario.failure", failure);
                            throw failure;
                        }
                    }

                    private static void containers() {
                        Oid[] holderOid = new Oid[1];
                        Oid[] holder2Oid = new Oid[1];
                        Oid[] emptyOid = new Oid[1];
                        Oid[] nullOid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                Child shared = new Child("Paris");
                                Child other = new Child("Lyon");
                                Child equal1 = new Child("Same");
                                Child equal2 = new Child("Same");
                                List<Child> sharedList = new ArrayList<>(Arrays.asList(shared, other, equal1, equal2, null));
                                Holder holder = new Holder();
                                holder.setName("h1");
                                holder.setDirect(shared);
                                holder.setList(sharedList);
                                holder.setSet(new LinkedHashSet<>(List.of(shared, other)));
                                Map<String, Child> byName = new LinkedHashMap<>();
                                byName.put("b", other);
                                byName.put("a", shared);
                                byName.put("n", null);
                                holder.setByName(byName);
                                Map<Child, String> byChild = new LinkedHashMap<>();
                                byChild.put(null, "none");
                                byChild.put(shared, "shared");
                                byChild.put(other, "other");
                                holder.setByChild(byChild);
                                holder.setArray(new Child[] {other, shared, null});
                                holder.setOpt(Optional.of(shared));
                                holder.setTags(Arrays.asList("b", null, "a", "b"));
                                holder.setTagSet(new LinkedHashSet<>(List.of("b", "a")));
                                Map<String, Integer> scores = new LinkedHashMap<>();
                                scores.put("math", 9);
                                scores.put("art", 7);
                                holder.setScores(scores);
                                Map<String[], String> arrayKeys = new LinkedHashMap<>();
                                arrayKeys.put(new String[] {"k"}, "v");
                                holder.setArrayKeys(arrayKeys);
                                holder.setMatrix(new String[][] {{"a", null}, {"b"}});
                                holder.setNumbers(new int[] {3, 1, 3});
                                holderOid[0] = tx.persist(holder);
                                Holder second = new Holder();
                                second.setName("h2");
                                second.setList(sharedList);
                                second.setDirect(other);
                                holder2Oid[0] = tx.persist(second);
                                Holder empty = new Holder();
                                empty.setName("empty");
                                empty.setOpt(Optional.empty());
                                emptyOid[0] = tx.persist(empty);
                                Holder nullOpt = new Holder();
                                nullOpt.setName("nullopt");
                                nullOid[0] = tx.persist(nullOpt);
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                Holder loaded = tx.get(holderOid[0], Holder.class);
                                print("containers.tags", joinStrings(loaded.getTags()));
                                print("containers.tagSet", String.join(",", loaded.getTagSet()));
                                print("containers.tagSetClass", loaded.getTagSet().getClass().getSimpleName());
                                print("containers.listClass", loaded.getList().getClass().getSimpleName());
                                print("containers.scoresClass", loaded.getScores().getClass().getSimpleName());
                                StringBuilder scores = new StringBuilder();
                                loaded.getScores().forEach((key, value) -> {
                                    if (scores.length() > 0) {
                                        scores.append(',');
                                    }
                                    scores.append(key).append('=').append(value);
                                });
                                print("containers.scores", scores);
                                print("containers.byNameNullValue",
                                        loaded.getByName().containsKey("n") && loaded.getByName().get("n") == null);
                                print("containers.byNameA", loaded.getByName().get("a").getName());
                                StringBuilder byNameKeys = new StringBuilder();
                                loaded.getByName().keySet().forEach(key -> {
                                    if (byNameKeys.length() > 0) {
                                        byNameKeys.append(',');
                                    }
                                    byNameKeys.append(key);
                                });
                                print("containers.byNameKeys", byNameKeys);
                                print("containers.byChildNull", loaded.getByChild().get(null));
                                print("containers.byChildShared", loaded.getByChild().get(loaded.getDirect()));
                                print("containers.list", joinChildNames(loaded.getList()));
                                print("containers.listSize", loaded.getList().size());
                                print("containers.equalDistinct",
                                        loaded.getList().get(2) != loaded.getList().get(3)
                                                && loaded.getList().get(2).equals(loaded.getList().get(3)));
                                print("containers.sharedSame", loaded.getList().get(0) == loaded.getDirect());
                                print("containers.optSame", loaded.getOpt().orElseThrow() == loaded.getDirect());
                                print("containers.array", Arrays.toString(namesOf(loaded.getArray())));
                                print("containers.arrayClass", loaded.getArray().getClass().getSimpleName());
                                print("containers.matrix",
                                        loaded.getMatrix()[0][0] + "," + String.valueOf(loaded.getMatrix()[0][1])
                                                + "," + loaded.getMatrix()[1][0]);
                                print("containers.numbers", Arrays.toString(loaded.getNumbers()));
                                Map.Entry<String[], String> arrayKeyEntry =
                                        loaded.getArrayKeys().entrySet().iterator().next();
                                print("containers.arrayKeys", arrayKeyEntry.getKey()[0] + "=" + arrayKeyEntry.getValue());
                                Holder second = tx.get(holder2Oid[0], Holder.class);
                                print("containers.aliasLost", second.getList() != loaded.getList());
                                print("containers.aliasChildSame",
                                        second.getList().get(0) == loaded.getDirect());
                                Holder empty = tx.get(emptyOid[0], Holder.class);
                                print("containers.optEmpty", empty.getOpt() != null && empty.getOpt().isEmpty());
                                Holder nullOpt = tx.get(nullOid[0], Holder.class);
                                print("containers.optNull", nullOpt.getOpt() == null);
                                tx.rollback();
                            }
                        }
                    }

                    private static void containerErrors() {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                Holder holder = new Holder();
                                holder.setName("badset");
                                BrokenSet broken = new BrokenSet();
                                broken.add(new Child("X"));
                                broken.add(new Child("X"));
                                holder.setSet(broken);
                                expect("errors.brokenSet", () -> tx.persist(holder));
                                expect("errors.brokenSetPoisoned", () -> tx.persist(new Child("Y")));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                Holder holder = new Holder();
                                holder.setName("badkeys");
                                Map<String[], String> arrayKeys = new LinkedHashMap<>();
                                arrayKeys.put(new String[] {"a"}, "1");
                                arrayKeys.put(new String[] {"a"}, "2");
                                holder.setArrayKeys(arrayKeys);
                                expect("errors.arrayKeyCollision", () -> tx.persist(holder));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                Box box = new Box();
                                List<Object> raw = new ArrayList<>();
                                raw.add(raw);
                                @SuppressWarnings({"unchecked", "rawtypes"})
                                List<List<String>> nested = (List) raw;
                                box.setNested(nested);
                                expect("errors.containerCycle", () -> tx.persist(box));
                                tx.rollback();
                            }
                        }
                    }

                    private static void cycles() {
                        Oid[] loopOid = new Oid[1];
                        Oid[] mixedOid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                Loop loop = new Loop();
                                loop.setName("root");
                                loop.setNext(loop);
                                List<Loop> kids = new ArrayList<>();
                                kids.add(loop);
                                loop.setKids(kids);
                                Map<String, Loop> byName = new LinkedHashMap<>();
                                byName.put("self", loop);
                                loop.setByName(byName);
                                Map<Loop, String> byLoop = new LinkedHashMap<>();
                                byLoop.put(loop, "self");
                                loop.setByLoop(byLoop);
                                loop.setArray(new Loop[] {loop, null});
                                loop.setOpt(Optional.of(loop));
                                loopOid[0] = tx.persist(loop);
                                Loop mixedLoop = new Loop();
                                mixedLoop.setName("mixedloop");
                                Mixed mixed = new Mixed("mix", mixedLoop);
                                mixedLoop.setMixed(mixed);
                                mixedOid[0] = tx.persist(mixed);
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                Loop loaded = tx.get(loopOid[0], Loop.class);
                                print("cycles.loopNext", loaded.getNext() == loaded);
                                print("cycles.loopKids", loaded.getKids().get(0) == loaded);
                                print("cycles.loopByName", loaded.getByName().get("self") == loaded);
                                print("cycles.loopByLoopKey",
                                        loaded.getByLoop().keySet().iterator().next() == loaded);
                                print("cycles.loopArray",
                                        loaded.getArray()[0] == loaded && loaded.getArray()[1] == null);
                                print("cycles.loopOpt", loaded.getOpt().orElseThrow() == loaded);
                                Mixed loadedMixed = tx.get(mixedOid[0], Mixed.class);
                                print("cycles.mixedName", loadedMixed.name());
                                print("cycles.mixedLoopName", loadedMixed.loop().getName());
                                print("cycles.mixedCloses", loadedMixed.loop().getMixed() == loadedMixed);
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                List<RecList> kids = new ArrayList<>();
                                RecList self = new RecList("self", kids);
                                kids.add(self);
                                expect("cycles.recordList", () -> tx.persist(self));
                                expect("cycles.recordListPoisoned", () -> tx.persist(new Child("Y")));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                List<RecB> bs = new ArrayList<>();
                                List<RecA> as = new ArrayList<>();
                                RecA a = new RecA("a", bs);
                                RecB b = new RecB("b", as);
                                bs.add(b);
                                as.add(a);
                                expect("cycles.recordMutual", () -> tx.persist(a));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                List<RecB> bs = new ArrayList<>();
                                List<RecA> as = new ArrayList<>();
                                RecA a = new RecA("a", bs);
                                RecB b = new RecB("b", as);
                                bs.add(b);
                                as.add(a);
                                Hub hub = new Hub();
                                hub.setName("hub");
                                hub.setA(a);
                                expect("cycles.hubSubcycle", () -> tx.persist(hub));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                print("cycles.loopStillThere", tx.get(loopOid[0], Loop.class).getName());
                                tx.rollback();
                            }
                        }
                    }

                    private static void attachment() {
                        Child owned = new Child("Owned");
                        Oid[] ownedOid = new Oid[1];
                        try (Database database = open()) {
                            Session first = database.session();
                            try (WriteTransaction tx = first.write()) {
                                registerAll(tx);
                                ownedOid[0] = tx.persist(owned);
                                print("attachment.sameTxAgain", tx.persist(owned).equals(ownedOid[0]));
                                tx.commit();
                            }
                            try (WriteTransaction tx = first.write()) {
                                registerAll(tx);
                                print("attachment.crossTx", code(() -> tx.persist(owned)));
                                print("attachment.crossTxRepair",
                                        tx.persist(new Child("Fresh")) != null);
                                tx.commit();
                            }
                            Session second = database.session();
                            try (WriteTransaction tx = second.write()) {
                                registerAll(tx);
                                print("attachment.crossSession", code(() -> tx.persist(owned)));
                                Holder holder = new Holder();
                                holder.setName("extern");
                                holder.setDirect(owned);
                                print("attachment.nestedCrossSession", code(() -> tx.persist(holder)));
                                tx.rollback();
                            }
                            second.close();
                            try (WriteTransaction tx = first.write()) {
                                registerAll(tx);
                                Child ghost = new Child("Ghost");
                                tx.persist(ghost);
                                tx.rollback();
                            }
                            try (WriteTransaction tx = first.write()) {
                                registerAll(tx);
                                Child ghostAgain = new Child("Ghost");
                                print("attachment.rollbackNewInstance", tx.persist(ghostAgain) != null);
                                tx.commit();
                            }
                            first.close();
                            Session third = database.session();
                            try (WriteTransaction tx = third.write()) {
                                registerAll(tx);
                                Oid[] again = new Oid[1];
                                print("attachment.afterSessionClose", code(() -> again[0] = tx.persist(owned)));
                                print("attachment.afterSessionCloseNewOid",
                                        again[0] != null && !again[0].equals(ownedOid[0]));
                                tx.commit();
                            }
                            third.close();
                        }
                    }

                    private static void identity() {
                        Oid[] childOid = new Oid[1];
                        Oid[] holderOid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                Child child = new Child("Kid");
                                childOid[0] = tx.persist(child);
                                Holder holder = new Holder();
                                holder.setName("holder");
                                holder.setDirect(child);
                                holderOid[0] = tx.persist(holder);
                                tx.commit();
                            }
                        }
                        try (Database database = openWith(childDefinition(), holderDefinition())) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                Holder holder = read.get(holderOid[0], Holder.class);
                                Child child = read.get(childOid[0], Child.class);
                                print("identity.readParentFirst", holder.getDirect() == child);
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                Child child = read.get(childOid[0], Child.class);
                                Holder holder = read.get(holderOid[0], Holder.class);
                                print("identity.readChildFirst", holder.getDirect() == child);
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                Holder holder = tx.get(holderOid[0], Holder.class);
                                print("identity.persistLoadedChild",
                                        tx.persist(holder.getDirect()).equals(childOid[0]));
                                tx.rollback();
                            }
                        }
                    }

                    private static void update() {
                        Oid[] aOid = new Oid[1];
                        Oid[] bOid = new Oid[1];
                        Oid[] holderOid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                Child a = new Child("A");
                                Child b = new Child("B");
                                aOid[0] = tx.persist(a);
                                bOid[0] = tx.persist(b);
                                Holder holder = new Holder();
                                holder.setName("orig");
                                holder.setDirect(a);
                                holder.setList(new ArrayList<>(List.of(a)));
                                holderOid[0] = tx.persist(holder);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                Holder loaded = tx.get(holderOid[0], Holder.class);
                                Child loadedB = tx.get(bOid[0], Child.class);
                                loaded.setDirect(loadedB);
                                loaded.setList(new ArrayList<>());
                                loaded.setName("updated");
                                tx.update(holderOid[0], loaded);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                print("update.directAfter", tx.get(holderOid[0], Holder.class).getDirect().getName());
                                print("update.oldChildAlive", tx.get(aOid[0], Child.class).getName());
                                print("update.typeMismatch",
                                        codeAndClass(() -> tx.update(holderOid[0], new Child("x"))));
                                Holder repair = new Holder();
                                repair.setName("repaired");
                                tx.update(holderOid[0], repair);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                Holder loaded = tx.get(holderOid[0], Holder.class);
                                print("update.afterRepair", loaded.getName());
                                loaded.setName("mutated");
                                tx.update(holderOid[0], loaded);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                print("update.sameInstanceRecaptured",
                                        tx.get(holderOid[0], Holder.class).getName());
                                tx.rollback();
                            }
                        }
                        // A cycle introduced through an already-attached record child
                        // must be rejected even though the child is not recaptured.
                        Oid[] recA = new Oid[1];
                        Oid[] recB = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                RecA a = new RecA("a", new ArrayList<>());
                                RecB b = new RecB("b", new ArrayList<>(List.of(a)));
                                recA[0] = tx.persist(a);
                                recB[0] = tx.persist(b);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                RecB loadedB = tx.get(recB[0], RecB.class);
                                RecA replacement = new RecA("a2", List.of(loadedB));
                                print("update.cycleThroughExisting", code(() -> tx.update(recA[0], replacement)));
                                print("update.cyclePoisoned",
                                        code(() -> tx.persist(new RecB("z", List.of()))));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                print("update.cycleOriginal", tx.get(recB[0], RecB.class).as().get(0).name());
                                tx.rollback();
                            }
                        }
                    }

                    private static void deleteScenario() {
                        String[] edges = {"direct", "list", "set", "mapValue", "mapKey", "array", "opt", "rollback"};
                        Oid[][] pairs = new Oid[edges.length][2];
                        Oid[] freeOid = new Oid[1];
                        Oid[] emptyHolderOid = new Oid[1];
                        Oid[] mutualA = new Oid[1];
                        Oid[] mutualB = new Oid[1];
                        Oid[] globalChild = new Oid[1];
                        Oid[] globalFirst = new Oid[1];
                        Oid[] globalSecond = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                for (int index = 0; index < edges.length; index++) {
                                    Child child = new Child(edges[index] + "Child");
                                    Holder holder = new Holder();
                                    holder.setName(edges[index]);
                                    applyEdge(holder, child, edges[index].equals("rollback") ? "direct" : edges[index]);
                                    pairs[index][0] = tx.persist(child);
                                    pairs[index][1] = tx.persist(holder);
                                }
                                Child free = new Child("Free");
                                freeOid[0] = tx.persist(free);
                                Holder emptyHolder = new Holder();
                                emptyHolder.setName("empty");
                                emptyHolder.setOpt(Optional.empty());
                                emptyHolderOid[0] = tx.persist(emptyHolder);
                                Loop loopA = new Loop();
                                loopA.setName("A");
                                Loop loopB = new Loop();
                                loopB.setName("B");
                                loopA.setNext(loopB);
                                loopB.setNext(loopA);
                                mutualB[0] = tx.persist(loopB);
                                mutualA[0] = tx.persist(loopA);
                                Child gc = new Child("Global");
                                globalChild[0] = tx.persist(gc);
                                Holder g1 = new Holder();
                                g1.setName("g1");
                                globalFirst[0] = tx.persist(g1);
                                Holder g2 = new Holder();
                                g2.setName("g2");
                                g2.setDirect(gc);
                                globalSecond[0] = tx.persist(g2);
                                tx.commit();
                            }
                            // Rollback after a referential failure restores the graph.
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                tx.delete(pairs[7][0]);
                                print("delete.rollbackBlocked", code(tx::commit));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                print("delete.rollbackRestores", tx.get(pairs[7][0], Child.class).getName());
                                tx.rollback();
                            }
                            for (int index = 0; index < edges.length - 1; index++) {
                                final int edgeIndex = index;
                                String edge = edges[index];
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    registerAll(tx);
                                    tx.delete(pairs[index][0]);
                                    print("delete." + edge, code(tx::commit));
                                    Holder repair = new Holder();
                                    repair.setName(edge);
                                    tx.update(pairs[index][1], repair);
                                    tx.commit();
                                }
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    registerAll(tx);
                                    print("delete." + edge + "Gone",
                                            code(() -> tx.get(pairs[edgeIndex][0], Child.class)));
                                    tx.rollback();
                                }
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                tx.delete(freeOid[0]);
                                print("delete.emptyOptional", code(tx::commit));
                            }
                            print("delete.emptyHolderAliveOid", emptyHolderOid[0] != null);
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                tx.delete(mutualA[0]);
                                print("delete.mutualOne", code(tx::commit));
                                tx.delete(mutualB[0]);
                                print("delete.mutualBoth", code(tx::commit));
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                tx.delete(globalChild[0]);
                                print("delete.globalFirst", code(tx::commit));
                                Holder g1 = new Holder();
                                g1.setName("g1");
                                tx.update(globalFirst[0], g1);
                                print("delete.globalStillBlocked", code(tx::commit));
                                Holder g2 = new Holder();
                                g2.setName("g2");
                                tx.update(globalSecond[0], g2);
                                print("delete.globalRepaired", code(tx::commit));
                            }
                        }
                    }

                    private static void collapse() {
                        Oid[] holderOid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                Holder holder = new Holder();
                                holder.setName("collapse");
                                holder.setSet(new LinkedHashSet<>(List.of(new Child("a"), new Child("b"))));
                                holderOid[0] = tx.persist(holder);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                Child.collapseEquality = true;
                                try {
                                    tx.get(holderOid[0], Holder.class);
                                    print("collapse.code", "none");
                                } catch (OzimdbException failure) {
                                    print("collapse.code", failure.code());
                                } finally {
                                    Child.collapseEquality = false;
                                }
                                print("collapse.afterReset", tx.get(holderOid[0], Holder.class).getSet().size());
                                tx.rollback();
                            }
                        }
                    }

                    private static void recordSet() {
                        Oid[] oid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                ChildSet childSet = new ChildSet(
                                        new LinkedHashSet<>(List.of(new Child("a"), new Child("b"))));
                                oid[0] = tx.persist(childSet);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                registerAll(tx);
                                ChildSet loaded = tx.get(oid[0], ChildSet.class);
                                print("recordset.size", loaded.children().size());
                                print("recordset.names", joinChildNames(new ArrayList<>(loaded.children())));
                                tx.rollback();
                            }
                        }
                    }

                    private static void applyEdge(Holder holder, Child child, String edge) {
                        switch (edge) {
                            case "direct" -> holder.setDirect(child);
                            case "list" -> holder.setList(new ArrayList<>(List.of(child)));
                            case "set" -> holder.setSet(new LinkedHashSet<>(List.of(child)));
                            case "mapValue" -> {
                                Map<String, Child> byName = new LinkedHashMap<>();
                                byName.put("k", child);
                                holder.setByName(byName);
                            }
                            case "mapKey" -> {
                                Map<Child, String> byChild = new LinkedHashMap<>();
                                byChild.put(child, "v");
                                holder.setByChild(byChild);
                            }
                            case "array" -> holder.setArray(new Child[] {child});
                            case "opt" -> holder.setOpt(Optional.of(child));
                            default -> throw new IllegalArgumentException("Unknown edge " + edge);
                        }
                    }

                    private static String joinStrings(List<String> values) {
                        StringBuilder joined = new StringBuilder();
                        for (String value : values) {
                            if (joined.length() > 0) {
                                joined.append(',');
                            }
                            joined.append(value == null ? "<null>" : value);
                        }
                        return joined.toString();
                    }

                    private static String joinChildNames(List<Child> values) {
                        StringBuilder joined = new StringBuilder();
                        for (Child value : values) {
                            if (joined.length() > 0) {
                                joined.append(',');
                            }
                            joined.append(value == null ? "<null>" : value.getName());
                        }
                        return joined.toString();
                    }

                    private static String[] namesOf(Child[] values) {
                        String[] names = new String[values.length];
                        for (int index = 0; index < values.length; index++) {
                            names[index] = values[index] == null ? "<null>" : values[index].getName();
                        }
                        return names;
                    }

                    private static void registerAll(WriteTransaction tx) {
                        tx.schemas().register(
                                childDefinition(), holderDefinition(), loopDefinition(), boxDefinition(),
                                mixedDefinition(), recADefinition(), recBDefinition(), recListDefinition(),
                                hubDefinition(), childSetDefinition());
                    }

                    private static SchemaDefinition childDefinition() {
                        return SchemaDefinition.builder(Child.class)
                                .field(field(Child.class, "name"), Child::getName)
                                .build();
                    }

                    private static SchemaDefinition holderDefinition() {
                        return SchemaDefinition.builder(Holder.class)
                                .field(field(Holder.class, "name"), Holder::getName)
                                .field(field(Holder.class, "direct"), Holder::getDirect)
                                .field(field(Holder.class, "list"), Holder::getList)
                                .field(field(Holder.class, "set"), Holder::getSet)
                                .field(field(Holder.class, "byName"), Holder::getByName)
                                .field(field(Holder.class, "byChild"), Holder::getByChild)
                                .field(field(Holder.class, "array"), Holder::getArray)
                                .field(field(Holder.class, "opt"), Holder::getOpt)
                                .field(field(Holder.class, "tags"), Holder::getTags)
                                .field(field(Holder.class, "tagSet"), Holder::getTagSet)
                                .field(field(Holder.class, "scores"), Holder::getScores)
                                .field(field(Holder.class, "arrayKeys"), Holder::getArrayKeys)
                                .field(field(Holder.class, "matrix"), Holder::getMatrix)
                                .field(field(Holder.class, "numbers"), Holder::getNumbers)
                                .build();
                    }

                    private static SchemaDefinition loopDefinition() {
                        return SchemaDefinition.builder(Loop.class)
                                .field(field(Loop.class, "name"), Loop::getName)
                                .field(field(Loop.class, "next"), Loop::getNext)
                                .field(field(Loop.class, "kids"), Loop::getKids)
                                .field(field(Loop.class, "byName"), Loop::getByName)
                                .field(field(Loop.class, "byLoop"), Loop::getByLoop)
                                .field(field(Loop.class, "array"), Loop::getArray)
                                .field(field(Loop.class, "opt"), Loop::getOpt)
                                .field(field(Loop.class, "mixed"), Loop::getMixed)
                                .build();
                    }

                    private static SchemaDefinition boxDefinition() {
                        return SchemaDefinition.builder(Box.class)
                                .field(field(Box.class, "nested"), Box::getNested)
                                .build();
                    }

                    private static SchemaDefinition hubDefinition() {
                        return SchemaDefinition.builder(Hub.class)
                                .field(field(Hub.class, "name"), Hub::getName)
                                .field(field(Hub.class, "a"), Hub::getA)
                                .build();
                    }

                    private static SchemaDefinition mixedDefinition() {
                        return SchemaDefinition.builder(Mixed.class)
                                .field(field(Mixed.class, "name"), Mixed::name)
                                .field(field(Mixed.class, "loop"), Mixed::loop)
                                .build();
                    }

                    private static SchemaDefinition recADefinition() {
                        return SchemaDefinition.builder(RecA.class)
                                .field(field(RecA.class, "name"), RecA::name)
                                .field(field(RecA.class, "bs"), RecA::bs)
                                .build();
                    }

                    private static SchemaDefinition recBDefinition() {
                        return SchemaDefinition.builder(RecB.class)
                                .field(field(RecB.class, "name"), RecB::name)
                                .field(field(RecB.class, "as"), RecB::as)
                                .build();
                    }

                    private static SchemaDefinition childSetDefinition() {
                        return SchemaDefinition.builder(ChildSet.class)
                                .field(field(ChildSet.class, "children"), ChildSet::children)
                                .build();
                    }

                    private static SchemaDefinition recListDefinition() {
                        return SchemaDefinition.builder(RecList.class)
                                .field(field(RecList.class, "name"), RecList::name)
                                .field(field(RecList.class, "kids"), RecList::kids)
                                .build();
                    }

                    private static Field field(Class<?> owner, String name) {
                        try {
                            return owner.getDeclaredField(name);
                        } catch (NoSuchFieldException exception) {
                            throw new IllegalStateException("Missing fixture field " + name, exception);
                        }
                    }

                    private static String code(Runnable action) {
                        try {
                            action.run();
                            return "none";
                        } catch (OzimdbException failure) {
                            return failure.code().name();
                        }
                    }

                    private static String codeAndClass(Runnable action) {
                        try {
                            action.run();
                            return "none";
                        } catch (RuntimeException failure) {
                            String code = failure instanceof OzimdbException ozimdb
                                    ? ozimdb.code().name() : "raw";
                            return code + "/" + failure.getClass().getSimpleName();
                        }
                    }

                    private static void expect(String key, Runnable action) {
                        print(key, code(action));
                    }

                    private static void print(String key, Object value) {
                        System.out.println(key + "=" + value);
                    }

                    private static Database open() {
                        return configuredBuilder().open();
                    }

                    private static Database openWith(SchemaDefinition... definitions) {
                        DatabaseBuilder builder = configuredBuilder();
                        for (SchemaDefinition definition : definitions) {
                            builder = builder.schema(definition);
                        }
                        return builder.open();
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
                }
                """;
    }

    static Map<String, String> sources() {
        Map<String, String> sources = new java.util.HashMap<>();
        sources.put("org/ozimdb/test/graphintegrity/Child.java", childClass());
        sources.put("org/ozimdb/test/graphintegrity/Holder.java", holderClass());
        sources.put("org/ozimdb/test/graphintegrity/Loop.java", loopClass());
        sources.put("org/ozimdb/test/graphintegrity/Mixed.java", mixedClass());
        sources.put("org/ozimdb/test/graphintegrity/RecA.java", recAClass());
        sources.put("org/ozimdb/test/graphintegrity/RecB.java", recBClass());
        sources.put("org/ozimdb/test/graphintegrity/RecList.java", recListClass());
        sources.put("org/ozimdb/test/graphintegrity/Hub.java", hubClass());
        sources.put("org/ozimdb/test/graphintegrity/Box.java", boxClass());
        sources.put("org/ozimdb/test/graphintegrity/ChildSet.java", childSetClass());
        sources.put("org/ozimdb/test/graphintegrity/BrokenSet.java", brokenSetClass());
        sources.put("org/ozimdb/test/graphintegrity/GraphIntegrityMain.java", mainClass());
        return sources;
    }
}
