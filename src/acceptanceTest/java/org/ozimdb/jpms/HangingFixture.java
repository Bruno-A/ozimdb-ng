package org.ozimdb.jpms;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A child fixture that deliberately outlives the harness timeout.
 *
 * <p>It sleeps for the requested duration and only then writes the marker, so a
 * test can prove the harness killed it before completion.</p>
 */
public final class HangingFixture {

    private HangingFixture() {
    }

    /**
     * Sleeps, then writes the marker.
     *
     * @param args the sleep duration in milliseconds and the marker path
     * @throws Exception when the sleep is interrupted or the marker cannot be written
     */
    public static void main(String[] args) throws Exception {
        System.out.println("sleeping=true");
        Thread.sleep(Long.parseLong(args[0]));
        Files.writeString(Path.of(args[1]), "finished");
    }
}
