package org.ozim.db.internal.schema.codec;

import java.util.List;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.schema.FieldDescriptor;

/**
 * The field-level facts a typed value read or write is checked against: the
 * field's shared enum vocabulary and its custom adapter identity.
 *
 * <p>A standalone value has no field, hence no vocabulary and no adapter pair
 * to agree with; a field value carries both, so an enum leaf anywhere inside
 * it must name a declared constant and an opaque value must carry the exact
 * adapter pair its descriptor declares.</p>
 *
 * @param enumNames the field's enum vocabulary, or {@code null} outside a field
 * @param adapterId the field's custom adapter ID, or {@code null} when absent
 * @param adapterVersion the field's custom adapter version, or {@code 0} when absent
 */
record FieldValueContext(List<String> enumNames, AdapterId adapterId, int adapterVersion) {

    /** The context of a standalone value, with no field facts to check. */
    static final FieldValueContext STANDALONE = new FieldValueContext(null, null, 0);

    /**
     * Returns the context of one persisted field.
     *
     * @param field the field descriptor
     * @return its value context
     */
    static FieldValueContext of(FieldDescriptor field) {
        return new FieldValueContext(field.enumNames(), field.adapterId(), field.adapterVersion());
    }
}
