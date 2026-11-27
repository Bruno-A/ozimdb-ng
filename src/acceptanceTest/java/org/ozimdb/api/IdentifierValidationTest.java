package org.ozimdb.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.ozim.db.api.Oid;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.OfflineErrorCode;
import org.ozim.db.api.exception.OfflineHistoryException;
import org.ozim.db.api.exception.OzimdbException;
import org.ozim.db.api.index.IndexId;
import org.ozim.db.api.index.TokenizerId;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.UpcasterId;

class IdentifierValidationTest {

    @Test
    void numericIdentifiersUseCanonicalPositiveDecimalValues() {
        Oid oid = Oid.parse("42");
        assertEquals(42L, oid.value());
        assertEquals("42", oid.toString());
        assertEquals(Oid.of(42), oid);
        assertTrue(oid.compareTo(Oid.of(43)) < 0);

        assertEquals(0L, TransactionId.genesis().value());
        assertEquals("0", TransactionId.genesis().toString());
        assertEquals(7L, TransactionId.of(7).value());
        assertEquals(1L, ClassId.of(1).value());
        assertEquals(2L, FieldId.of(2).value());
        assertEquals(3L, IndexId.of(3).value());
    }

    @Test
    void numericIdentifiersRejectInvalidInputDeterministically() {
        for (String invalid : new String[] {null, "", " ", "0", "-1", "+1", " 1", "1 ", "1.0", "x",
                "9223372036854775808"}) {
            assertThrows(IllegalArgumentException.class, () -> Oid.parse(invalid), "Oid.parse(" + invalid + ")");
        }
        assertThrows(IllegalArgumentException.class, () -> Oid.of(0));
        assertThrows(IllegalArgumentException.class, () -> Oid.of(-1));
        assertThrows(IllegalArgumentException.class, () -> TransactionId.of(0));
        assertThrows(IllegalArgumentException.class, () -> TransactionId.parse("0"));
        assertThrows(IllegalArgumentException.class, () -> ClassId.of(0));
        assertThrows(IllegalArgumentException.class, () -> FieldId.of(0));
        assertThrows(IllegalArgumentException.class, () -> IndexId.of(0));
    }

    @Test
    void opaqueIdentifiersRejectNullAndBlankValues() {
        for (String invalid : new String[] {null, "", " ", "\t\n"}) {
            assertThrows(IllegalArgumentException.class, () -> UpcasterId.of(invalid));
            assertThrows(IllegalArgumentException.class, () -> AdapterId.of(invalid));
            assertThrows(IllegalArgumentException.class, () -> TokenizerId.of(invalid));
            assertThrows(IllegalArgumentException.class, () -> KeyId.of(invalid));
        }
        assertEquals("adapter", AdapterId.of("adapter").value());
        assertEquals("tokenizer", TokenizerId.of("tokenizer").value());
        assertEquals("upcaster", UpcasterId.of("upcaster").value());
    }

    @Test
    void keyIdsEnforceStrictUtf8ByteLength() {
        String oneByte = "a";
        String oneHundredTwentyEightBytes = "a".repeat(128);
        String oneHundredTwentyNineBytes = "a".repeat(129);
        assertEquals(1, KeyId.of(oneByte).value().getBytes(StandardCharsets.UTF_8).length);
        assertEquals(128, KeyId.of(oneHundredTwentyEightBytes).value().getBytes(StandardCharsets.UTF_8).length);
        assertThrows(IllegalArgumentException.class, () -> KeyId.of(oneHundredTwentyNineBytes));
        assertThrows(IllegalArgumentException.class, () -> KeyId.of("\uD800"));
    }

    @Test
    void exceptionHierarchiesExposeStableCodesAndOperations() {
        OzimdbException core = new OzimdbException(ErrorCode.INVALID_CONFIGURATION, "open", "invalid", null) {};
        assertEquals(ErrorCode.INVALID_CONFIGURATION, core.code());
        assertEquals("open", core.operation());

        OfflineHistoryException offline = new OfflineHistoryException(
                OfflineErrorCode.SOURCE_BUSY, "open", null, "busy", null);
        assertEquals(OfflineErrorCode.SOURCE_BUSY, offline.code());
        assertEquals("open", offline.operation());
        assertFalse(OzimdbException.class.isAssignableFrom(offline.getClass()));
    }
}
