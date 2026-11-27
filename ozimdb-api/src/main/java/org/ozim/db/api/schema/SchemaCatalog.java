package org.ozim.db.api.schema;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;

/**
 * Immutable class-independent schema snapshot with optional Runtime Java Bindings.
 *
 * <p>Construction is package-private for the engine/bootstrap milestone. The
 * Foundation snapshot copies all inputs but does not yet assign the live-catalog
 * error taxonomy to missing entries.</p>
 */
public final class SchemaCatalog {
    private final Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors;
    private final Map<Class<?>, ClassId> runtimeJavaBindings;
    private final Map<ClassId, Integer> currentVersions;
    private final Set<ClassId> classes;

    SchemaCatalog() {
        this(Map.of(), Map.of(), Set.of());
    }

    SchemaCatalog(
            Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors,
            Map<Class<?>, ClassId> runtimeJavaBindings,
            Set<ClassId> classes) {
        Map<ClassId, Map<Integer, SchemaDescriptor>> descriptorCopy = new LinkedHashMap<>();
        Map<ClassId, Integer> versionCopy = new TreeMap<>();
        if (descriptors == null || runtimeJavaBindings == null || classes == null) {
            throw new IllegalArgumentException("Catalog maps and class set cannot be null");
        }
        for (Map.Entry<ClassId, Map<Integer, SchemaDescriptor>> classEntry : descriptors.entrySet()) {
            ClassId classId = classEntry.getKey();
            Map<Integer, SchemaDescriptor> versions = classEntry.getValue();
            if (classId == null || versions == null) {
                throw new IllegalArgumentException("Catalog Class IDs and version maps cannot be null");
            }
            Map<Integer, SchemaDescriptor> versionSnapshots = new TreeMap<>();
            for (Map.Entry<Integer, SchemaDescriptor> versionEntry : versions.entrySet()) {
                Integer version = versionEntry.getKey();
                SchemaDescriptor descriptor = versionEntry.getValue();
                if (version == null || version <= 0 || descriptor == null
                        || !classId.equals(descriptor.classId()) || version != descriptor.schemaVersion()) {
                    throw new IllegalArgumentException("Catalog descriptor identity/version mismatch");
                }
                versionSnapshots.put(version, descriptor);
                versionCopy.merge(classId, version, Integer::max);
            }
            descriptorCopy.put(classId, Collections.unmodifiableMap(versionSnapshots));
        }

        Map<Class<?>, ClassId> bindingCopy = new LinkedHashMap<>();
        for (Map.Entry<Class<?>, ClassId> entry : runtimeJavaBindings.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                throw new IllegalArgumentException("Runtime Java Binding classes and Class IDs cannot be null");
            }
            bindingCopy.put(entry.getKey(), entry.getValue());
        }

        Set<ClassId> classCopy = new LinkedHashSet<>();
        for (ClassId classId : classes) {
            if (classId == null) {
                throw new IllegalArgumentException("Catalog classes cannot contain null");
            }
            classCopy.add(classId);
        }

        this.descriptors = Collections.unmodifiableMap(descriptorCopy);
        this.runtimeJavaBindings = Collections.unmodifiableMap(bindingCopy);
        this.currentVersions = Collections.unmodifiableMap(versionCopy);
        this.classes = Collections.unmodifiableSet(classCopy);
    }

    public ClassId classId(Class<?> type) {
        if (type == null) {
            throw new IllegalArgumentException("Java type cannot be null");
        }
        ClassId classId = runtimeJavaBindings.get(type);
        if (classId == null) {
            throw classNotRegistered("classId", null, "No runtime Java binding is present in this catalog");
        }
        return classId;
    }

    public int currentVersion(ClassId classId) {
        if (classId == null) {
            throw new IllegalArgumentException("Class ID cannot be null");
        }
        Integer version = currentVersions.get(classId);
        if (version == null) {
            throw classNotRegistered("currentVersion", classId,
                    "No schema descriptor is present for this Class ID");
        }
        return version;
    }

    public SchemaDescriptor descriptor(ClassId classId, int version) {
        if (classId == null) {
            throw new IllegalArgumentException("Class ID cannot be null");
        }
        if (version <= 0) {
            throw new IllegalArgumentException("Schema version must be positive");
        }
        Map<Integer, SchemaDescriptor> versions = descriptors.get(classId);
        SchemaDescriptor descriptor = versions == null ? null : versions.get(version);
        if (descriptor == null) {
            throw classNotRegistered("descriptor", classId,
                    "No schema descriptor is present for this Class ID/version");
        }
        return descriptor;
    }

    public Set<ClassId> classes() {
        return classes;
    }

    private static SchemaException classNotRegistered(String operation, ClassId classId, String message) {
        return new SchemaException(
                ErrorCode.CLASS_NOT_REGISTERED,
                operation,
                new SchemaException.Context(null, classId),
                message,
                null);
    }
}
