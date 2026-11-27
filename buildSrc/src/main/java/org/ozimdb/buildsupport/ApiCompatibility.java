package org.ozimdb.buildsupport;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/** Checks the normalized API manifest against an approved additive-compatibility baseline. */
public final class ApiCompatibility {

    private static final Comparator<Map<String, Object>> CHANGE_ORDER =
            Comparator.comparing((Map<String, Object> change) -> changeKind(change))
                    .thenComparing(change -> JsonSupport.string(change.get("symbol"), "change symbol"))
                    .thenComparing(change -> JsonSupport.string(change.getOrDefault("change", ""), "change"));

    private ApiCompatibility() {
    }

    public static Result checkFiles(Path baseline, Path current, Path report) throws IOException {
        Result result = compare(JsonSupport.readObject(baseline), JsonSupport.readObject(current));
        JsonSupport.writeFile(report, result.report());
        return result;
    }

    public static Result compare(Map<String, Object> baseline, Map<String, Object> current) {
        Map<String, Object> baselineManifest = validatedManifest(baseline, "baseline");
        Map<String, Object> currentManifest = validatedManifest(current, "current API");

        List<Map<String, Object>> additions = new ArrayList<>();
        List<Map<String, Object>> violations = new ArrayList<>();

        Set<String> baselinePackages = new TreeSet<>(JsonSupport.stringList(baselineManifest.get("packages"), "baseline packages"));
        Set<String> currentPackages = new TreeSet<>(JsonSupport.stringList(currentManifest.get("packages"), "current packages"));
        for (String name : baselinePackages) {
            if (!currentPackages.contains(name)) {
                addViolation(violations, "package", name, "removed");
            }
        }
        for (String name : currentPackages) {
            if (!baselinePackages.contains(name)) {
                addViolation(violations, "package", name, "added-outside-contract");
            }
        }

        Map<String, Map<String, Object>> baselineTypes = indexTypes(baselineManifest, "baseline");
        Map<String, Map<String, Object>> currentTypes = indexTypes(currentManifest, "current API");
        Set<String> typeNames = new TreeSet<>();
        typeNames.addAll(baselineTypes.keySet());
        typeNames.addAll(currentTypes.keySet());
        for (String name : typeNames) {
            Map<String, Object> before = baselineTypes.get(name);
            Map<String, Object> after = currentTypes.get(name);
            if (before == null) {
                addAddition(additions, "type", name);
            } else if (after == null) {
                addViolation(violations, "type", name, "removed");
            } else {
                compareType(name, before, after, additions, violations);
            }
        }

        additions.sort(CHANGE_ORDER);
        violations.sort(CHANGE_ORDER);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("additions", additions.size());
        summary.put("violations", violations.size());
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("schemaVersion", 1);
        report.put("artifact", ApiManifest.ARTIFACT);
        report.put("status", violations.isEmpty() ? "compatible" : "incompatible");
        report.put("summary", summary);
        report.put("additions", additions);
        report.put("violations", violations);
        return new Result(report, violations.isEmpty());
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            System.err.println("Usage: ApiCompatibility <baseline.json> <current.json> <report.json>");
            System.exit(2);
            return;
        }
        Result result = checkFiles(Path.of(args[0]), Path.of(args[1]), Path.of(args[2]));
        if (!result.compatible()) {
            System.exit(1);
        }
    }

    private static Map<String, Object> validatedManifest(Map<String, Object> manifest, String description) {
        int schemaVersion = JsonSupport.integer(manifest.get("schemaVersion"), description + " schemaVersion");
        if (schemaVersion != ApiManifest.SCHEMA_VERSION) {
            throw new IllegalArgumentException(description + " has unsupported schemaVersion " + schemaVersion);
        }
        String artifact = JsonSupport.string(manifest.get("artifact"), description + " artifact");
        if (!ApiManifest.ARTIFACT.equals(artifact)) {
            throw new IllegalArgumentException(description + " has unexpected artifact " + artifact);
        }
        JsonSupport.stringList(manifest.get("packages"), description + " packages");
        JsonSupport.objectList(manifest.get("types"), description + " types");
        return manifest;
    }

    private static Map<String, Map<String, Object>> indexTypes(Map<String, Object> manifest, String description) {
        Map<String, Map<String, Object>> result = new LinkedHashMap<>();
        for (Map<String, Object> type : JsonSupport.objectList(manifest.get("types"), description + " types")) {
            String name = JsonSupport.string(type.get("name"), description + " type name");
            if (result.put(name, type) != null) {
                throw new IllegalArgumentException(description + " contains duplicate type " + name);
            }
        }
        return result;
    }

    private static void compareType(
            String name,
            Map<String, Object> before,
            Map<String, Object> after,
            List<Map<String, Object>> additions,
            List<Map<String, Object>> violations) {
        if (!Objects.equals(before.get("kind"), after.get("kind"))) {
            addViolation(violations, "type", name, "kind-changed");
        }
        compareModifiers(name, "type", before, after, violations);
        if (!Objects.equals(before.get("superclass"), after.get("superclass"))) {
            addViolation(violations, "type", name, "superclass-changed");
        }

        Set<String> beforeInterfaces = strings(before.get("interfaces"));
        Set<String> afterInterfaces = strings(after.get("interfaces"));
        for (String implemented : beforeInterfaces) {
            if (!afterInterfaces.contains(implemented)) {
                addViolation(violations, "interface", name + " implements " + implemented, "removed");
            }
        }
        if (!Objects.equals(before.get("typeParameters"), after.get("typeParameters"))) {
            addViolation(violations, "type", name, "type-parameters-changed");
        }

        List<String> beforePermitted = permitted(before);
        List<String> afterPermitted = permitted(after);
        if (before.get("permittedSubclasses") == null && after.get("permittedSubclasses") != null) {
            addViolation(violations, "type", name, "sealed-added");
        } else if (before.get("permittedSubclasses") != null && after.get("permittedSubclasses") == null) {
            addViolation(violations, "type", name, "sealed-removed");
        }
        for (String permitted : beforePermitted) {
            if (!afterPermitted.contains(permitted)) {
                addViolation(violations, "permitted-subclass", name + " permits " + permitted, "removed");
            }
        }

        if (!Objects.equals(before.get("recordComponents"), after.get("recordComponents"))) {
            addViolation(violations, "record", name, "components-changed");
        }

        compareConstructors(name, before, after, additions, violations);
        compareFields(name, before, after, additions, violations);
        compareMethods(name, before, after, additions, violations);
        compareEnumConstants(name, before, after, additions, violations);
    }

    private static void compareConstructors(
            String typeName,
            Map<String, Object> before,
            Map<String, Object> after,
            List<Map<String, Object>> additions,
            List<Map<String, Object>> violations) {
        Map<String, Map<String, Object>> beforeMembers = indexedMembers(
                before.get("constructors"), "descriptor", typeName + " constructors");
        Map<String, Map<String, Object>> afterMembers = indexedMembers(
                after.get("constructors"), "descriptor", typeName + " constructors");
        for (String descriptor : beforeMembers.keySet()) {
            String symbol = typeName + ".<init>" + descriptor;
            Map<String, Object> oldMember = beforeMembers.get(descriptor);
            Map<String, Object> newMember = afterMembers.get(descriptor);
            if (newMember == null) {
                addViolation(violations, "constructor", symbol, "removed");
            } else {
                compareExecutable("constructor", symbol, oldMember, newMember, violations);
            }
        }
        for (String descriptor : afterMembers.keySet()) {
            if (!beforeMembers.containsKey(descriptor)) {
                addAddition(additions, "constructor", typeName + ".<init>" + descriptor);
            }
        }
    }

    private static void compareFields(
            String typeName,
            Map<String, Object> before,
            Map<String, Object> after,
            List<Map<String, Object>> additions,
            List<Map<String, Object>> violations) {
        Map<String, Map<String, Object>> beforeMembers = indexedMembers(before.get("fields"), "name", typeName + " fields");
        Map<String, Map<String, Object>> afterMembers = indexedMembers(after.get("fields"), "name", typeName + " fields");
        for (String name : beforeMembers.keySet()) {
            String symbol = typeName + "." + name;
            Map<String, Object> oldMember = beforeMembers.get(name);
            Map<String, Object> newMember = afterMembers.get(name);
            if (newMember == null) {
                addViolation(violations, "field", symbol, "removed");
                continue;
            }
            if (!Objects.equals(oldMember.get("descriptor"), newMember.get("descriptor"))
                    || !Objects.equals(oldMember.get("genericType"), newMember.get("genericType"))) {
                addViolation(violations, "field", symbol, "type-changed");
            }
            compareModifiers(symbol, "field", oldMember, newMember, violations);
        }
        for (String name : afterMembers.keySet()) {
            if (!beforeMembers.containsKey(name)) {
                addAddition(additions, "field", typeName + "." + name);
            }
        }
    }

    private static void compareMethods(
            String typeName,
            Map<String, Object> before,
            Map<String, Object> after,
            List<Map<String, Object>> additions,
            List<Map<String, Object>> violations) {
        Map<String, Map<String, Object>> beforeMembers = indexedMembers(
                before.get("methods"), "key", typeName + " methods");
        Map<String, Map<String, Object>> afterMembers = indexedMembers(
                after.get("methods"), "key", typeName + " methods");
        for (String key : beforeMembers.keySet()) {
            Map<String, Object> oldMember = beforeMembers.get(key);
            Map<String, Object> newMember = afterMembers.get(key);
            String symbol = methodSymbol(typeName, oldMember);
            if (newMember == null) {
                addViolation(violations, "method", symbol, "removed");
            } else {
                compareExecutable("method", symbol, oldMember, newMember, violations);
            }
        }
        for (String key : afterMembers.keySet()) {
            if (beforeMembers.containsKey(key)) {
                continue;
            }
            Map<String, Object> member = afterMembers.get(key);
            String symbol = methodSymbol(typeName, member);
            if (strings(member.get("modifiers")).contains("abstract")) {
                addViolation(violations, "method", symbol, "abstract-method-added");
            } else {
                addAddition(additions, "method", symbol);
            }
        }
    }

    private static void compareEnumConstants(
            String typeName,
            Map<String, Object> before,
            Map<String, Object> after,
            List<Map<String, Object>> additions,
            List<Map<String, Object>> violations) {
        Object oldValue = before.get("enumConstants");
        Object newValue = after.get("enumConstants");
        List<String> oldOrder = oldValue == null
                ? List.of() : JsonSupport.stringList(oldValue, "enum constants");
        List<String> newOrder = newValue == null
                ? List.of() : JsonSupport.stringList(newValue, "enum constants");
        Set<String> oldConstants = new LinkedHashSet<>(oldOrder);
        Set<String> newConstants = new LinkedHashSet<>(newOrder);
        boolean closed = typeName.equals("org.ozim.db.api.exception.OfflineErrorCode")
                || typeName.equals("org.ozim.db.api.integrity.VerificationIssueCode");
        if (closed) {
            if (!oldOrder.equals(newOrder)) {
                addViolation(violations, "enum", typeName, "closed-enum-changed");
            }
            return;
        }
        for (String name : oldConstants) {
            if (!newConstants.contains(name)) {
                addViolation(violations, "enum-constant", typeName + "." + name, "removed");
            }
        }
        for (String name : newConstants) {
            if (!oldConstants.contains(name)) {
                addAddition(additions, "enum-constant", typeName + "." + name);
            }
        }
        List<String> oldRetained = oldOrder.stream().filter(newConstants::contains).toList();
        List<String> newRetained = newOrder.stream().filter(oldConstants::contains).toList();
        if (!oldRetained.equals(newRetained)) {
            addViolation(violations, "enum", typeName, "constant-order-changed");
        }
    }

    private static void compareExecutable(
            String kind,
            String symbol,
            Map<String, Object> before,
            Map<String, Object> after,
            List<Map<String, Object>> violations) {
        if (!Objects.equals(before.get("descriptor"), after.get("descriptor"))) {
            addViolation(violations, kind, symbol, "return-type-changed");
        }
        if (!Objects.equals(before.get("genericSignature"), after.get("genericSignature"))
                || !Objects.equals(before.get("typeParameters"), after.get("typeParameters"))) {
            addViolation(violations, kind, symbol, "generic-signature-changed");
        }
        compareModifiers(symbol, kind, before, after, violations);

        Set<String> oldCheckedThrows = strings(before.get("checkedThrows"));
        Set<String> newCheckedThrows = strings(after.get("checkedThrows"));
        for (String thrown : newCheckedThrows) {
            if (!oldCheckedThrows.contains(thrown)) {
                addViolation(violations, kind, symbol, "checked-exception-added:" + thrown);
            }
        }
    }

    private static void compareModifiers(
            String symbol,
            String kind,
            Map<String, Object> before,
            Map<String, Object> after,
            List<Map<String, Object>> violations) {
        Set<String> oldModifiers = strings(before.get("modifiers"));
        Set<String> newModifiers = strings(after.get("modifiers"));
        if (visibility(newModifiers) < visibility(oldModifiers)) {
            addViolation(violations, kind, symbol, "visibility-reduced");
        }
        if (newModifiers.contains("final") && !oldModifiers.contains("final")) {
            addViolation(violations, kind, symbol, "final-added");
        }
        if (newModifiers.contains("abstract") && !oldModifiers.contains("abstract")) {
            addViolation(violations, kind, symbol, "abstract-added");
        }
        if (!Objects.equals(oldModifiers.contains("static"), newModifiers.contains("static"))) {
            addViolation(violations, kind, symbol, "static-changed");
        }
        if (!Objects.equals(oldModifiers.contains("native"), newModifiers.contains("native"))) {
            addViolation(violations, kind, symbol, "native-changed");
        }
    }

    private static int visibility(Set<String> modifiers) {
        if (modifiers.contains("public")) {
            return 2;
        }
        if (modifiers.contains("protected")) {
            return 1;
        }
        return 0;
    }

    private static Map<String, Map<String, Object>> indexedMembers(
            Object value,
            String keyName,
            String description) {
        Map<String, Map<String, Object>> result = new LinkedHashMap<>();
        for (Map<String, Object> member : JsonSupport.objectList(value, description)) {
            String key = switch (keyName) {
                case "descriptor" -> JsonSupport.string(member.get("descriptor"), description + " descriptor");
                case "name" -> JsonSupport.string(member.get("name"), description + " name");
                case "key" -> JsonSupport.string(member.get("name"), description + " name")
                        + JsonSupport.string(member.get("parameterDescriptor"), description + " parameters");
                default -> throw new IllegalArgumentException("Unknown member key " + keyName);
            };
            if (result.put(key, member) != null) {
                throw new IllegalArgumentException(description + " contains duplicate member " + key);
            }
        }
        return result;
    }

    private static String methodSymbol(String typeName, Map<String, Object> method) {
        return typeName + "#" + JsonSupport.string(method.get("name"), "method name")
                + JsonSupport.string(method.get("parameterDescriptor"), "method parameters");
    }

    private static Set<String> strings(Object value) {
        return value == null ? Set.of() : new TreeSet<>(JsonSupport.stringList(value, "string array"));
    }

    private static List<String> permitted(Map<String, Object> type) {
        Object value = type.get("permittedSubclasses");
        return value == null ? List.of() : JsonSupport.stringList(value, "permittedSubclasses");
    }

    private static void addAddition(List<Map<String, Object>> additions, String kind, String symbol) {
        additions.add(Map.of("kind", kind, "symbol", symbol));
    }

    private static void addViolation(
            List<Map<String, Object>> violations,
            String kind,
            String symbol,
            String change) {
        violations.add(Map.of("kind", kind, "symbol", symbol, "change", change));
    }

    private static String changeKind(Map<String, Object> change) {
        return JsonSupport.string(change.get("kind"), "change kind");
    }

    public record Result(Map<String, Object> report, boolean compatible) {
    }
}
