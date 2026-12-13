package org.ozim.db.internal.engine;

import java.util.Map;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaType;
import org.ozim.db.internal.schema.codec.DurableCatalogBinding;

/**
 * Cross-descriptor catalog validation shared by log and checkpoint replay.
 *
 * <p>Every retained descriptor's direct superclass and every recursive
 * reference target must resolve in the retained catalog, and every catalog
 * binding must target a retained descriptor. Replay runs this only after a
 * whole schema transaction (or a whole checkpoint) has been applied, so
 * self-references and same-transaction targets resolve; a violation is
 * durable corruption, never a partially published catalog.</p>
 */
final class CatalogValidator {

    private CatalogValidator() {
    }

    static void validate(
            Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors,
            Map<ClassId, DurableCatalogBinding> catalogBindings) {
        for (Map.Entry<ClassId, Map<Integer, SchemaDescriptor>> entry : descriptors.entrySet()) {
            for (SchemaDescriptor descriptor : entry.getValue().values()) {
                ClassId superclass = descriptor.superclassClassId();
                if (superclass != null && !descriptors.containsKey(superclass)) {
                    throw new LogReplay.ReplayCorruption(
                            "A retained descriptor names an unregistered superclass: "
                                    + descriptor.classId() + " -> " + superclass);
                }
                for (FieldDescriptor field : descriptor.fields()) {
                    requireReferenceTargets(field.type(), descriptor, descriptors);
                }
            }
        }
        for (DurableCatalogBinding binding : catalogBindings.values()) {
            Map<Integer, SchemaDescriptor> versions = descriptors.get(binding.classId());
            if (versions == null || !versions.containsKey(binding.targetVersion())) {
                throw new LogReplay.ReplayCorruption(
                        "A catalog binding targets a descriptor that is not retained: "
                                + binding.classId() + "/" + binding.targetVersion());
            }
        }
    }

    private static void requireReferenceTargets(
            SchemaType type,
            SchemaDescriptor owner,
            Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors) {
        if (type instanceof SchemaType.ReferenceType reference) {
            if (!descriptors.containsKey(reference.targetClassId())) {
                throw new LogReplay.ReplayCorruption(
                        "A retained descriptor references an unregistered Class ID: "
                                + owner.classId() + " -> " + reference.targetClassId());
            }
            return;
        }
        if (type instanceof SchemaType.ArrayType array) {
            requireReferenceTargets(array.element(), owner, descriptors);
        } else if (type instanceof SchemaType.ListType list) {
            requireReferenceTargets(list.element(), owner, descriptors);
        } else if (type instanceof SchemaType.SetType set) {
            requireReferenceTargets(set.element(), owner, descriptors);
        } else if (type instanceof SchemaType.OptionalType optional) {
            requireReferenceTargets(optional.value(), owner, descriptors);
        } else if (type instanceof SchemaType.MapType map) {
            requireReferenceTargets(map.key(), owner, descriptors);
            requireReferenceTargets(map.value(), owner, descriptors);
        }
    }
}
