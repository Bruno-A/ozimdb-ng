package org.ozim.db.api.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;

class SchemaCatalogContractAcceptanceTest {

    @Test
    void missingRuntimeBindingUsesClassNotRegistered() {
        SchemaCatalog catalog = new SchemaCatalog();
        SchemaException failure = assertThrows(SchemaException.class, () -> catalog.classId(String.class));
        assertEquals(ErrorCode.CLASS_NOT_REGISTERED, failure.code());
        assertEquals("classId", failure.operation());
    }

    @Test
    void missingClassAndVersionUseClassNotRegistered() {
        SchemaCatalog catalog = new SchemaCatalog();
        ClassId classId = ClassId.of(1);

        SchemaException versionFailure = assertThrows(
                SchemaException.class, () -> catalog.currentVersion(classId));
        assertEquals(ErrorCode.CLASS_NOT_REGISTERED, versionFailure.code());
        assertEquals("currentVersion", versionFailure.operation());

        SchemaException descriptorFailure = assertThrows(
                SchemaException.class, () -> catalog.descriptor(classId, 1));
        assertEquals(ErrorCode.CLASS_NOT_REGISTERED, descriptorFailure.code());
        assertEquals("descriptor", descriptorFailure.operation());
    }

    @Test
    void registrationLookupUsesClassNotRegistered() {
        SchemaRegistration registration = new SchemaRegistration(Map.of());
        SchemaException failure = assertThrows(
                SchemaException.class, () -> registration.classId(String.class));
        assertEquals(ErrorCode.CLASS_NOT_REGISTERED, failure.code());
        assertEquals("classId", failure.operation());
    }
}
