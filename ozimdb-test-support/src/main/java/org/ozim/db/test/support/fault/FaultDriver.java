package org.ozim.db.test.support.fault;

import java.io.IOException;

/**
 * The deterministic injection seam of the durable-storage fault driver.
 *
 * <p>The production seam reports every durable boundary it reaches. The driver
 * decides, from its plan, whether the boundary proceeds or fails. A driver that
 * injects nothing lets every operation succeed, so the same seam serves both
 * the deterministic fault tests and the ordinary tests.</p>
 *
 * <p>This interface is not compatibility API. It is test infrastructure.</p>
 */
public interface FaultDriver {

    /**
     * Reports that a durable boundary was reached.
     *
     * @param event the reached boundary
     * @param point the artifact and offset involved
     * @throws IOException when the plan injects a failure at this boundary
     */
    void reached(FaultEvent event, FaultPoint point) throws IOException;
}
