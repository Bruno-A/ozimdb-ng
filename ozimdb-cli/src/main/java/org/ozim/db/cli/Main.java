package org.ozim.db.cli;

import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.exception.DurabilityException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.OfflineErrorCode;
import org.ozim.db.api.exception.OfflineHistoryException;
import org.ozim.db.api.history.HistoryTarget;
import org.ozim.db.api.history.OfflineHistory;
import org.ozim.db.api.history.OfflineOptions;
import org.ozim.db.api.history.RestoreOptions;
import org.ozim.db.api.history.RestoreResult;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.SigningKey;
import org.ozim.db.api.integrity.SigningKeyProvider;
import org.ozim.db.api.integrity.VerificationKey;
import org.ozim.db.api.integrity.VerificationKeyProvider;
import org.ozim.db.api.integrity.VerificationReport;

/**
 * The {@code ozimdb} command-line entry point (ticket 26).
 *
 * <p>The three commands route through the shared Java API only:
 * {@code verify} prints the deterministic Verification Report JSON to stdout,
 * {@code export} publishes through the API and keeps stdout empty, and
 * {@code restore} prints the deterministic Restore Result JSON to stdout.
 * Diagnostics are single lines on stderr. Exit codes are the contracted
 * {@code 0} success, {@code 1} unexpected internal failure, {@code 2} usage
 * error, {@code 3} source, integrity, or target failure, and {@code 4}
 * output, destination, or publication failure (public API contract section
 * 10.4). A failed {@code verify} still emits the report it produced; a
 * failure before any report exists (usage, key loading, a busy source)
 * emits no stdout document.</p>
 */
public final class Main {

    private static final Pattern UUID_TEXT = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final Pattern TRANSACTION_TEXT = Pattern.compile("[0-9]+");
    private static final Pattern INSTANT_TEXT = Pattern.compile(
            "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,9})?Z");

    /** The three contracted commands, each with its wire name. */
    enum Command {
        VERIFY("verify"),
        EXPORT("export"),
        RESTORE("restore");

        private final String wire;

        Command(String wire) {
            this.wire = wire;
        }

        String wire() {
            return wire;
        }

        static Command fromWire(String text) {
            for (Command command : values()) {
                if (command.wire.equals(text)) {
                    return command;
                }
            }
            return null;
        }
    }

    /** One parsed {@code <key-id>=<path>} key option. */
    record KeyArgument(String keyId, Path path) {
    }

    private static final Set<String> KNOWN_OPTIONS = Set.of(
            "--expect-uuid", "--verification-key", "--transaction-id", "--at", "--output",
            "--integrity-mode", "--signing-key");
    private static final Map<Command, Set<String>> ALLOWED = Map.of(
            Command.VERIFY, Set.of("--expect-uuid", "--verification-key"),
            Command.EXPORT, Set.of("--expect-uuid", "--verification-key", "--transaction-id", "--at", "--output"),
            Command.RESTORE, Set.of("--expect-uuid", "--verification-key", "--transaction-id", "--at",
                    "--integrity-mode", "--signing-key"));
    private static final Set<String> REPEATABLE = Set.of("--verification-key");

    private Main() {
    }

    /**
     * Runs the CLI and exits with the contracted exit code.
     *
     * @param args the command arguments
     */
    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    static int run(String[] args, PrintStream stdout, PrintStream stderr) {
        Parsed parsed;
        try {
            parsed = parse(args);
        } catch (UsageException failure) {
            stderr.print("ozimdb: usage error: " + failure.getMessage() + "\n");
            stderr.flush();
            return 2;
        }
        Command command = parsed.command;
        String commandName = command.wire();
        try {
            List<VerificationKey> verificationKeys =
                    PemKeys.loadVerificationKeys(parsed.verificationKeys);
            SigningKey signingKey = parsed.signingKey == null
                    ? null
                    : PemKeys.loadSigningKey(parsed.signingKey);
            OfflineOptions.Builder offline = OfflineOptions.builder();
            if (parsed.expectedUuid != null) {
                offline = offline.expectDatabaseUuid(parsed.expectedUuid);
            }
            if (!verificationKeys.isEmpty()) {
                List<VerificationKey> trusted = List.copyOf(verificationKeys);
                VerificationKeyProvider provider = () -> trusted;
                offline = offline.verificationKeys(provider);
            }
            try (OfflineHistory history = OfflineHistory.open(parsed.source, offline.build())) {
                switch (command) {
                    case VERIFY -> {
                        VerificationReport report = history.verificationReport();
                        stdout.print(Reports.verification(report) + "\n");
                        stdout.flush();
                        return 0;
                    }
                    case EXPORT -> history.export(parsed.output, parsed.target);
                    case RESTORE -> {
                        RestoreOptions.Builder restore = RestoreOptions.builder();
                        if (parsed.integrityMode != null) {
                            restore = restore.integrityMode(parsed.integrityMode);
                        }
                        if (signingKey != null) {
                            SigningKeyProvider signer = () -> signingKey;
                            restore = restore.signer(signer);
                        }
                        RestoreResult result = history.restore(parsed.destination, parsed.target, restore.build());
                        stdout.print(Reports.restore(result) + "\n");
                        stdout.flush();
                    }
                }
            }
            return 0;
        } catch (PemKeys.KeyFailure failure) {
            stderr.print("ozimdb " + commandName + ": invalid key configuration: "
                    + failure.getMessage() + "\n");
            stderr.flush();
            return 3;
        } catch (OfflineHistoryException failure) {
            OfflineErrorCode code = failure.code();
            if (command == Command.VERIFY
                    && code == OfflineErrorCode.VERIFICATION_FAILED
                    && failure.context().verificationReport() != null) {
                stdout.print(Reports.verification(failure.context().verificationReport()) + "\n");
                stdout.flush();
            }
            operational(stderr, command, code.name(), phrase(code));
            return isOutputFailure(code) ? 4 : 3;
        } catch (DurabilityException failure) {
            operational(stderr, command, failure.code().name(), phrase(failure.code()));
            return 4;
        } catch (RuntimeException failure) {
            stderr.print("ozimdb " + commandName + ": internal failure: "
                    + failure.getClass().getSimpleName() + "\n");
            stderr.flush();
            return 1;
        }
    }

    private static void operational(PrintStream stderr, Command command, String code, String phrase) {
        stderr.print("ozimdb " + command.wire() + ": " + code + ": " + phrase + "\n");
        stderr.flush();
    }

    private static boolean isOutputFailure(OfflineErrorCode code) {
        return switch (code) {
            case OUTPUT_EXISTS, OUTPUT_IO_ERROR, DESTINATION_NOT_EMPTY, DESTINATION_IO_ERROR,
                 PUBLICATION_FAILED -> true;
            default -> false;
        };
    }

    private static String phrase(OfflineErrorCode code) {
        return switch (code) {
            case SOURCE_BUSY -> "source is in use; close it and retry";
            case VERIFICATION_FAILED -> "source failed verification; see the verification report on stdout";
            case TARGET_NOT_FOUND -> "target not found; check the transaction id or timestamp";
            case ELIGIBLE_CHECKPOINT_INVALID ->
                "the eligible checkpoint is invalid; the source cannot be reconstructed";
            case OUTPUT_EXISTS -> "output already exists; choose a new output path";
            case OUTPUT_IO_ERROR -> "output could not be written";
            case DESTINATION_NOT_EMPTY ->
                "destination is not an empty directory; choose an empty destination";
            case DESTINATION_IO_ERROR ->
                "destination is not usable; check the destination path and signing key";
            case PUBLICATION_FAILED -> "result publication outcome is unknown; check the output path";
            default -> "offline operation failed";
        };
    }

    private static String phrase(ErrorCode code) {
        if (code == ErrorCode.DURABILITY_UNSUPPORTED) {
            return "durable publication is not supported on this platform";
        }
        return "operation failed";
    }

    // ---- parsing ----

    private static Parsed parse(String[] args) {
        if (args.length == 0) {
            throw new UsageException("missing command");
        }
        Command command = Command.fromWire(args[0]);
        if (command == null) {
            throw new UsageException("unknown command: " + args[0]);
        }
        Set<String> allowed = ALLOWED.get(command);
        List<String> positional = new ArrayList<>();
        Map<String, String> single = new java.util.HashMap<>();
        List<KeyArgument> verificationKeys = new ArrayList<>();
        KeyArgument signingArgument = null;
        for (int index = 1; index < args.length; index++) {
            String token = args[index];
            if (!token.startsWith("--") || token.length() == 2) {
                positional.add(token);
                continue;
            }
            if (!KNOWN_OPTIONS.contains(token)) {
                throw new UsageException("unknown option: " + token);
            }
            if (!allowed.contains(token)) {
                throw new UsageException("option not allowed for " + command.wire() + ": " + token);
            }
            if (index + 1 >= args.length) {
                throw new UsageException("missing value for " + token);
            }
            String value = args[++index];
            if (REPEATABLE.contains(token)) {
                verificationKeys.add(keyArgument(token, value));
            } else if (single.containsKey(token)) {
                throw new UsageException("duplicate option: " + token);
            } else {
                single.put(token, value);
                if ("--signing-key".equals(token)) {
                    signingArgument = keyArgument(token, value);
                }
            }
        }
        if (positional.isEmpty()) {
            throw new UsageException("missing source argument");
        }
        if (command == Command.RESTORE && positional.size() < 2) {
            throw new UsageException("missing destination argument");
        }
        int expected = command == Command.RESTORE ? 2 : 1;
        if (positional.size() > expected) {
            throw new UsageException("unexpected argument: " + positional.get(expected));
        }
        Parsed parsed = new Parsed();
        parsed.command = command;
        parsed.source = Path.of(positional.get(0));
        if (command == Command.RESTORE) {
            parsed.destination = Path.of(positional.get(1));
        }
        if (command == Command.EXPORT && !single.containsKey("--output")) {
            throw new UsageException("missing required option: --output");
        }
        parsed.output = single.get("--output") == null ? null : Path.of(single.get("--output"));
        if (command != Command.VERIFY) {
            boolean byTransaction = single.containsKey("--transaction-id");
            boolean byInstant = single.containsKey("--at");
            if (byTransaction && byInstant) {
                throw new UsageException("--transaction-id and --at are mutually exclusive");
            }
            if (!byTransaction && !byInstant) {
                throw new UsageException("exactly one of --transaction-id or --at is required");
            }
            parsed.target = byTransaction
                    ? HistoryTarget.atTransaction(transactionId(single.get("--transaction-id")))
                    : HistoryTarget.atOrBefore(instant(single.get("--at")));
        }
        String uuidText = single.get("--expect-uuid");
        if (uuidText != null) {
            if (!UUID_TEXT.matcher(uuidText).matches()) {
                throw new UsageException("invalid --expect-uuid: " + uuidText);
            }
            parsed.expectedUuid = UUID.fromString(uuidText);
        }
        String modeText = single.get("--integrity-mode");
        if (modeText != null) {
            try {
                parsed.integrityMode = IntegrityMode.valueOf(modeText);
            } catch (IllegalArgumentException failure) {
                throw new UsageException("invalid --integrity-mode: " + modeText);
            }
        }
        parsed.verificationKeys = verificationKeys;
        parsed.signingKey = signingArgument;
        return parsed;
    }

    private static KeyArgument keyArgument(String option, String value) {
        int equals = value.indexOf('=');
        if (equals <= 0 || equals == value.length() - 1) {
            throw new UsageException("invalid " + option + ": expected <key-id>=<path>");
        }
        String keyId = value.substring(0, equals);
        try {
            org.ozim.db.api.integrity.KeyId.of(keyId);
        } catch (IllegalArgumentException failure) {
            throw new UsageException("invalid " + option + ": expected <key-id>=<path>");
        }
        return new KeyArgument(keyId, Path.of(value.substring(equals + 1)));
    }

    private static TransactionId transactionId(String text) {
        if (!TRANSACTION_TEXT.matcher(text).matches()) {
            throw new UsageException("invalid --transaction-id: " + text);
        }
        try {
            long value = Long.parseLong(text);
            return value == 0 ? TransactionId.genesis() : TransactionId.of(value);
        } catch (IllegalArgumentException failure) {
            throw new UsageException("invalid --transaction-id: " + text);
        }
    }

    private static Instant instant(String text) {
        if (!INSTANT_TEXT.matcher(text).matches()) {
            throw new UsageException("invalid --at: " + text);
        }
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException failure) {
            throw new UsageException("invalid --at: " + text);
        }
    }

    private static final class Parsed {
        private Command command;
        private Path source;
        private Path destination;
        private Path output;
        private HistoryTarget target;
        private UUID expectedUuid;
        private IntegrityMode integrityMode;
        private List<KeyArgument> verificationKeys = List.of();
        private KeyArgument signingKey;
    }

    private static final class UsageException extends RuntimeException {
        private UsageException(String detail) {
            super(detail);
        }
    }
}
