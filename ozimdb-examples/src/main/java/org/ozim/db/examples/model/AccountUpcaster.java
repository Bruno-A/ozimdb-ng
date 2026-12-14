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
 * <p>Version 1 persisted the balance as a {@code long}; version 2 persists it
 * as an {@code int}. The step copies the owner unchanged and narrows the
 * balance exactly: a balance outside the {@code int} range fails the
 * migration instead of wrapping.</p>
 *
 * <p>An Upcaster is pure and deterministic. It transforms the final
 * post-migration values, and it never performs I/O or consults a clock.</p>
 */
public final class AccountUpcaster implements Upcaster {

    /** The class identity of the migrated account. */
    public static final ClassId ACCOUNT_CLASS_ID = ClassId.of(1);

    /** The field identity of the persisted owner. */
    public static final FieldId OWNER_FIELD_ID = FieldId.of(1);

    /** The field identity of the persisted balance. */
    public static final FieldId BALANCE_FIELD_ID = FieldId.of(2);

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
        long balance = ((IRValue.IntegralValue) source.fields().get(BALANCE_FIELD_ID)).value();
        Map<FieldId, IRValue> fields = new LinkedHashMap<>();
        fields.put(OWNER_FIELD_ID, source.fields().get(OWNER_FIELD_ID));
        fields.put(BALANCE_FIELD_ID, new IRValue.IntegralValue(
                IRValue.IntegralWidth.INT, Math.toIntExact(balance)));
        return new IRObject(source.classId(), toVersion(), fields);
    }
}
