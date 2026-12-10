package org.ozim.db.internal.engine;

import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.internal.schema.runtime.ClassBinding;

/** One resolved schema-registration plan staged by a write transaction. */
final class PlannedRegistration {

    final Class<?> type;
    final ClassId classId;
    final boolean newDescriptor;
    final SchemaDescriptor descriptor;
    final ClassBinding binding;

    PlannedRegistration(
            Class<?> type,
            ClassId classId,
            boolean newDescriptor,
            SchemaDescriptor descriptor,
            ClassBinding binding) {
        this.type = type;
        this.classId = classId;
        this.newDescriptor = newDescriptor;
        this.descriptor = descriptor;
        this.binding = binding;
    }
}
