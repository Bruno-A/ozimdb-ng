package org.ozim.db.examples.model;

import java.util.LinkedHashMap;
import java.util.Map;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.Upcaster;
import org.ozim.db.api.schema.UpcasterId;

/**
 * An Upcaster that migrates an account from schema version 1 to version 2.
 *
 * <p>An Upcaster is pure and deterministic. It transforms the final
 * post-migration values, and it never performs I/O or consults a clock.</p>
 */
public final class AccountUpcaster implements Upcaster {

    /** The class identity of the migrated account. */
    public static final ClassId ACCOUNT_CLASS_ID = ClassId.of(1);

    /** The field identity of the persisted balance. */
    public static final FieldId BALANCE_FIELD_ID = FieldId.of(2);

    /** The field identity added by schema version 2. */
    public static final FieldId CURRENCY_FIELD_ID = FieldId.of(3);

    @Override
    public UpcasterId id() {
        return UpcasterId.of("account-v1-to-v2");
    }

    @Override
    public ClassId classId() {
        return ACCOUNT_CLASS_ID;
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
        Map<FieldId, IRValue> fields = new LinkedHashMap<>(source.fields());
        fields.put(CURRENCY_FIELD_ID, new IRValue.StringValue("EUR"));
        return new IRObject(source.classId(), toVersion(), fields);
    }
}
