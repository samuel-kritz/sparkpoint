package io.github.samuelkritz.sparkpoint.observation;

import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import java.time.Instant;
import java.util.Objects;

/**
 * A satellite saw a fire, or something hot enough to look like one, at a place and time.
 *
 * @param location   the centre of the detected pixel
 * @param time       when the satellite passed over
 * @param confidence how sure the source is that this is a real fire
 */
public record FireDetection(GeoPoint location, Instant time, Confidence confidence) implements Observation {

    /**
     * How sure the source is that a detection is a real fire, from least to most sure. These are the
     * categories NASA FIRMS reports for VIIRS; the adapter maps other sources onto them.
     */
    public enum Confidence {
        LOW,
        NOMINAL,
        HIGH
    }

    public FireDetection {
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(time, "time");
        Objects.requireNonNull(confidence, "confidence");
    }
}
