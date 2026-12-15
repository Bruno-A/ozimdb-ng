package org.ozim.db.internal.engine;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.ozim.db.api.Oid;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.api.config.DurabilityUnsupportedReason;
import org.ozim.db.api.exception.DurabilityException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.OfflineErrorCode;
import org.ozim.db.api.exception.OfflineHistoryException;
import org.ozim.db.api.history.HistoryTarget;
import org.ozim.db.api.history.ResolvedHistoryTarget;
import org.ozim.db.api.integrity.VerificationIssue;
import org.ozim.db.api.integrity.VerificationReport;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.schema.SchemaType;
import org.ozim.db.internal.schema.codec.DurableCatalogBinding;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.schema.codec.DurableMigrationStep;
import org.ozim.db.internal.storage.publication.Manifest;
import org.ozim.db.internal.storage.publication.PublicationNames;
import org.ozim.db.internal.storage.seam.DurableStorage;

/**
 * Deterministic canonical JSON export of one reconstructed historical state
 * (Export Document version 1) and its atomic publication.
 *
 * <p>The document is compact UTF-8 without a BOM and with a single trailing
 * LF; object fields are emitted in the fixed contract order, never sorted.
 * All 64-bit identities outside the embedded Verification Report are decimal
 * strings; strings reject unpaired surrogates and escape only JSON-required
 * characters. Publication writes a unique sibling temporary file, forces it,
 * atomically moves it onto an absent output path, and synchronizes the parent
 * directory through the durable-storage seam. A failure before the move is a
 * definitive {@code OUTPUT_IO_ERROR} and leaves no output; a parent-sync
 * failure after the move is instead the ambiguous {@code PUBLICATION_FAILED}:
 * the document was published, the cleanup delete is best-effort, and the
 * outcome may therefore leave the output in place.
 * On Windows, where no portable directory synchronization exists in Java 17,
 * export fails with {@code DURABILITY_UNSUPPORTED} before any file is created.</p>
 */
final class HistoricalStateExporter {

    private HistoricalStateExporter() {
    }


    static void export(
            Path source,
            VerificationReport report,
            Manifest manifest,
            OfflineReconstruction.Result result,
            Path output,
            DurableStorage storage) {
        requireNotWindows(output);
        Path absolute = output.toAbsolutePath().normalize();
        if (Files.exists(absolute, LinkOption.NOFOLLOW_LINKS)) {
            throw offline(
                    OfflineErrorCode.OUTPUT_EXISTS,
                    source,
                    report,
                    result,
                    absolute,
                    "The export output already exists: " + absolute,
                    null);
        }
        byte[] document;
        try {
            document = HistoricalExportDocument.write(source, manifest, report, result);
        } catch (HistoricalExportDocument.Unrepresentable failure) {
            throw offline(
                    OfflineErrorCode.OUTPUT_IO_ERROR,
                    source,
                    report,
                    result,
                    absolute,
                    "The historical state cannot be represented as a canonical export document: "
                            + failure.getMessage(),
                    failure);
        }
        publish(source, report, result, absolute, document, storage);
    }

    private static void requireNotWindows(Path output) {
        String osName = System.getProperty("os.name");
        if (osName == null || !osName.toLowerCase(Locale.ROOT).startsWith("windows")) {
            return;
        }
        throw new DurabilityException(
                ErrorCode.DURABILITY_UNSUPPORTED,
                "export",
                new DurabilityException.Context(
                        DurabilityProfile.strictLocal(),
                        output,
                        osName,
                        DurabilityUnsupportedReason.WINDOWS_DIRECTORY_SYNC_UNAVAILABLE),
                "Offline export publishes by atomic move and directory synchronization, which Java 17 "
                        + "cannot synchronize on " + osName + ".",
                null);
    }

    private static void publish(
            Path source,
            VerificationReport report,
            OfflineReconstruction.Result result,
            Path output,
            byte[] document,
            DurableStorage storage) {
        Path parent = output.getParent();
        if (parent == null || !Files.isDirectory(parent)) {
            throw offline(
                    OfflineErrorCode.OUTPUT_IO_ERROR,
                    source,
                    report,
                    result,
                    output,
                    "The export output parent directory does not exist: " + parent,
                    null);
        }
        Path temporary = parent.resolve(
                PublicationNames.temporaryName(output.getFileName().toString(), UUID.randomUUID()));
        boolean published = false;
        try {
            try (FileChannel channel = FileChannel.open(
                    temporary, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(document);
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
                channel.force(true);
            }
            try {
                Files.move(temporary, output, StandardCopyOption.ATOMIC_MOVE);
                published = true;
            } catch (FileAlreadyExistsException failure) {
                throw offline(
                        OfflineErrorCode.OUTPUT_EXISTS,
                        source,
                        report,
                        result,
                        output,
                        "The export output already exists: " + output,
                        failure);
            } catch (AtomicMoveNotSupportedException failure) {
                throw offline(
                        OfflineErrorCode.OUTPUT_IO_ERROR,
                        source,
                        report,
                        result,
                        output,
                        "The export output cannot be published atomically: " + failure.getMessage(),
                        failure);
            }
            try {
                storage.syncDirectory(parent);
            } catch (IOException failure) {
                deleteQuietly(output);
                published = false;
                boolean present = Files.exists(output, LinkOption.NOFOLLOW_LINKS);
                throw offline(
                        OfflineErrorCode.PUBLICATION_FAILED,
                        source,
                        report,
                        result,
                        output,
                        "The export output was published by atomic move but its durability is ambiguous: "
                                + "the parent directory could not be confirmed durable, and the output "
                                + (present
                                        ? "is still present; the outcome is unknown and must be checked at "
                                                + output
                                        : "was removed by cleanup, but no-effect is not proved")
                                + ": " + failure.getMessage(),
                        failure);
            }
        } catch (OfflineHistoryException failure) {
            throw failure;
        } catch (IOException failure) {
            throw offline(
                    OfflineErrorCode.OUTPUT_IO_ERROR,
                    source,
                    report,
                    result,
                    output,
                    "The export output could not be written: " + failure.getMessage(),
                    failure);
        } finally {
            if (!published) {
                deleteQuietly(temporary);
            }
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException | RuntimeException ignored) {
            // Best-effort residue cleanup; the primary failure is already reported.
        }
    }

    private static OfflineHistoryException offline(
            OfflineErrorCode code,
            Path source,
            VerificationReport report,
            OfflineReconstruction.Result result,
            Path output,
            String message,
            Throwable cause) {
        return new OfflineHistoryException(
                code,
                "export",
                EngineOfflineHistory.context(
                        source,
                        result.target().requestedTarget(),
                        result.target(),
                        output,
                        null,
                        report),
                message,
                cause);
    }
}
