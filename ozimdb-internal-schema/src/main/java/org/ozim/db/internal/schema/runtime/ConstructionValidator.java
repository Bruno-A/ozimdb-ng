package org.ozim.db.internal.schema.runtime;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InaccessibleObjectException;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.ozim.db.api.schema.ClassId;

/**
 * Validates the exact construction shape of a registered class without
 * executing any constructor: a record must persist every component and expose
 * its exact canonical constructor; a concrete POJO must expose an accessible
 * no-arg constructor and writable persisted fields. Missing shape fails with
 * {@code INVALID_SCHEMA_DEFINITION}; inaccessible shape in a named module
 * fails with {@code MODULE_NOT_OPEN}.
 */
final class ConstructionValidator {

    private ConstructionValidator() {
    }

    static void validateConstruction(Class<?> type, ClassId classId, List<SchemaRuntime.FieldPlan> plans) {
        if (type.isRecord()) {
            RecordComponent[] components = type.getRecordComponents();
            Set<String> selected = new HashSet<>();
            for (SchemaRuntime.FieldPlan plan : plans) {
                selected.add(plan.descriptor().name());
            }
            Class<?>[] componentTypes = new Class<?>[components.length];
            for (int index = 0; index < components.length; index++) {
                componentTypes[index] = components[index].getType();
                if (!selected.contains(components[index].getName())) {
                    throw SchemaRuntime.invalidDefinition(classId, null,
                            "The record component " + components[index].getName() + " of "
                                    + type.getTypeName() + " is not persisted; every record "
                                    + "component must be persisted for canonical construction");
                }
            }
            Constructor<?> canonical;
            try {
                canonical = type.getDeclaredConstructor(componentTypes);
            } catch (NoSuchMethodException exception) {
                throw SchemaRuntime.invalidDefinition(classId, null,
                        "The record " + type.getTypeName() + " has no exact canonical constructor");
            }
            try {
                canonical.setAccessible(true);
            } catch (InaccessibleObjectException exception) {
                throw SchemaRuntime.notOpen(type, classId, SchemaRuntime.REGISTER, exception);
            }
            return;
        }
        if (!Modifier.isAbstract(type.getModifiers())) {
            Constructor<?> noArg;
            try {
                noArg = type.getDeclaredConstructor();
            } catch (NoSuchMethodException exception) {
                throw SchemaRuntime.invalidDefinition(classId, null,
                        "The POJO " + type.getTypeName() + " has no accessible no-arg constructor");
            }
            try {
                noArg.setAccessible(true);
            } catch (InaccessibleObjectException exception) {
                throw SchemaRuntime.notOpen(type, classId, SchemaRuntime.REGISTER, exception);
            }
        }
        for (SchemaRuntime.FieldPlan plan : plans) {
            try {
                plan.field().setAccessible(true);
            } catch (InaccessibleObjectException exception) {
                throw SchemaRuntime.notOpen(
                        plan.field().getDeclaringClass(), classId, SchemaRuntime.REGISTER, exception);
            }
        }
    }

    static boolean isRecordComponent(Class<?> type, Field field) {
        for (RecordComponent recordComponent : type.getRecordComponents()) {
            if (recordComponent.getName().equals(field.getName())
                    && field.getDeclaringClass() == type
                    && field.getType() == recordComponent.getType()) {
                return true;
            }
        }
        return false;
    }
}
