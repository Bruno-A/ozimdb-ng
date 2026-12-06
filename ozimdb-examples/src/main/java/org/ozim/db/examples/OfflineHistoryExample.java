package org.ozim.db.examples;

import java.nio.file.Path;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.history.HistoryTarget;
import org.ozim.db.api.history.HydrationOptions;
import org.ozim.db.api.history.MaterializedHistory;
import org.ozim.db.api.history.OfflineHistory;
import org.ozim.db.api.history.OfflineOptions;
import org.ozim.db.api.history.RestoreOptions;
import org.ozim.db.api.history.RestoreResult;
import org.ozim.db.api.integrity.VerificationReport;

/**
 * Example 6: offline verification, reconstruction, export, and State Restore.
 *
 * <p>The read-only offline operations stay available on every platform, while
 * the export and the restore publish durable output and therefore fail on a
 * platform without strict durable publication.</p>
 */
public final class OfflineHistoryExample {

    private OfflineHistoryExample() {
    }

    /**
     * Runs the example.
     *
     * @param args the source directory, the export path, and the restore path
     */
    public static void main(String[] args) {
        Path source = Path.of(args[0]);
        Path export = Path.of(args[1]);
        Path restore = Path.of(args[2]);
        HistoryTarget target = HistoryTarget.atTransaction(TransactionId.of(1));

        try (OfflineHistory history = OfflineHistory.open(source, OfflineOptions.builder().build())) {
            VerificationReport report = history.verificationReport();
            System.out.println("verification=" + report.status());

            MaterializedHistory materialized = history.materialize(target, HydrationOptions.builder().build());
            System.out.println("materialized=" + materialized.objects().size());

            history.export(export, target);

            RestoreResult result = history.restore(restore, target, RestoreOptions.builder().build());
            System.out.println("restored=" + result.counts().objects());
        }
    }
}
