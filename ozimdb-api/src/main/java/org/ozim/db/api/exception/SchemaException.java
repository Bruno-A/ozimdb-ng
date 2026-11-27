package org.ozim.db.api.exception;

import java.util.List;
import org.ozim.db.api.Oid;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.SchemaType;
import org.ozim.db.api.schema.UpcasterId;

/**
 * A schema definition, graph capture, migration, or hydration failure.
 */
public class SchemaException extends OzimdbException {
    private final Context context;

    /**
     * Creates a schema failure without structured context.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param message the human-readable message
     * @param cause the original cause, or null
     */
    public SchemaException(ErrorCode code, String operation, String message, Throwable cause) {
        this(code, operation, null, message, cause);
    }

    /**
     * Creates a schema failure without structured context or cause.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param message the human-readable message
     */
    public SchemaException(ErrorCode code, String operation, String message) {
        this(code, operation, null, message, null);
    }

    /**
     * Creates a schema failure with structured context.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param context the structured context, or null when inapplicable
     * @param message the human-readable message
     * @param cause the original cause, or null
     */
    public SchemaException(
            ErrorCode code, String operation, Context context, String message, Throwable cause) {
        super(code, operation, message, cause);
        this.context = context;
    }

    /**
     * Returns the schema context, if any.
     *
     * @return the structured context, or null
     */
    public Context context() {
        return context;
    }

    /**
     * Immutable schema, migration, construction, accessor, and graph diagnostics.
     *
     * @param oid the affected managed object identity, when applicable
     * @param classId the affected durable class identity, when applicable
     * @param javaBinaryName the informational Java binary name, when applicable
     * @param sourceVersion the source schema version, when applicable
     * @param targetVersion the target schema version, when applicable
     * @param upcasterId the Upcaster identity, when applicable
     * @param constructionStrategy the construction strategy, when applicable
     * @param constructionPhase the construction phase, when applicable
     * @param componentName the record component or member name, when applicable
     * @param fieldId the durable field identity, when applicable
     * @param adapterId the adapter identity, when applicable
     * @param expectedSchemaType the expected schema type, when applicable
     * @param actualSchemaType the actual schema type, when applicable
     * @param declaredReferenceTargetClassId the declared reference target
     * @param actualReferenceTargetClassId the actual reference target
     * @param boundType the exact bound Java type, when applicable
     * @param boundModule the exact bound module, when applicable
     * @param boundClassLoader the exact bound class loader, when applicable
     * @param accessorPath the accessor path, when applicable
     * @param containerPath the structural-container path, when applicable
     * @param cyclePath the directed OID cycle, when applicable
     * @param finalFields the unsupported persisted final fields, when applicable
     */
    public record Context(
            Oid oid,
            ClassId classId,
            String javaBinaryName,
            Integer sourceVersion,
            Integer targetVersion,
            UpcasterId upcasterId,
            String constructionStrategy,
            String constructionPhase,
            String componentName,
            FieldId fieldId,
            AdapterId adapterId,
            SchemaType expectedSchemaType,
            SchemaType actualSchemaType,
            ClassId declaredReferenceTargetClassId,
            ClassId actualReferenceTargetClassId,
            Class<?> boundType,
            Module boundModule,
            ClassLoader boundClassLoader,
            String accessorPath,
            String containerPath,
            List<Oid> cyclePath,
            List<String> finalFields) {

        /** Creates an empty context for failures without structured details. */
        public Context() {
            this(null, null, null, null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null);
        }

        /** Creates OID-and-class schema context. */
        public Context(Oid oid, ClassId classId) {
            this(oid, classId, null, null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null);
        }

        /** Creates OID, class, and field schema context. */
        public Context(Oid oid, ClassId classId, FieldId fieldId) {
            this(oid, classId, null, null, null, null, null, null, null, fieldId, null, null, null,
                    null, null, null, null, null, null, null, null, null);
        }

        /** Defensively copies graph details while retaining nullable semantics. */
        public Context {
            if (cyclePath != null) {
                cyclePath = List.copyOf(cyclePath);
            }
            if (finalFields != null) {
                finalFields = List.copyOf(finalFields);
            }
        }
    }
}
