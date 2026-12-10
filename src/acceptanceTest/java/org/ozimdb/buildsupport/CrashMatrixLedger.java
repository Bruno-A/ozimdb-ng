package org.ozimdb.buildsupport;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes the crash coverage ledger of the Durable Core crash matrix.
 *
 * <p>The ledger is the machine-readable record the clean-build definition
 * retains: every executed cell, the crash-matrix row and case it covers, and the
 * Integrity Mode it ran in. The build verifies the ledger independently, so a
 * case that did not run in every mode fails the gate.</p>
 */
public final class CrashMatrixLedger {

    private CrashMatrixLedger() {
    }

    /**
     * One case of one crash-matrix row.
     *
     * @param name the case identifier
     * @param description what the case proves
     * @param modes the Integrity Modes the case ran in
     */
    public record CaseCoverage(String name, String description, List<String> modes) {
    }

    /**
     * Writes the ledger of one acceptance run.
     *
     * @param file the ledger file
     * @param integrityModes the Integrity Modes every case runs in
     * @param rows the cases of every crash-matrix row, keyed by row identifier
     * @param cells the executed cells
     * @throws IOException when the ledger cannot be written
     */
    public static void write(
            Path file,
            List<String> integrityModes,
            Map<String, List<CaseCoverage>> rows,
            List<Map<String, Object>> cells)
            throws IOException {
        List<Object> documentedRows = new ArrayList<>();
        for (Map.Entry<String, List<CaseCoverage>> row : rows.entrySet()) {
            List<Object> cases = new ArrayList<>();
            for (CaseCoverage coverage : row.getValue()) {
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("case", coverage.name());
                entry.put("description", coverage.description());
                entry.put("modes", coverage.modes());
                cases.add(entry);
            }
            Map<String, Object> documented = new LinkedHashMap<>();
            documented.put("row", row.getKey());
            documented.put("cases", cases);
            documentedRows.add(documented);
        }
        Map<String, Object> ledger = new LinkedHashMap<>();
        ledger.put("schemaVersion", 1);
        ledger.put("status", "executed");
        ledger.put("integrityModes", integrityModes);
        ledger.put("rows", documentedRows);
        ledger.put("cells", cells);
        JsonSupport.writeFile(file, ledger);
    }
}
