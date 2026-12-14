package io.github.samuelkritz.sparkpoint.observation;

import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import java.time.Instant;
import java.util.Objects;

/**
 * The US Air Quality Index at a place, either measured or forecast.
 *
 * @param location where the monitor or forecast area is
 * @param time     when it was measured, or the start of the period a forecast covers
 * @param aqi      the index: 0 is clean air, and the published scale ends at 500, though heavy smoke
 *                 has been reported above it, so no upper limit is enforced
 * @param kind     whether this was measured or forecast
 */
public record AirQualityReading(GeoPoint location, Instant time, int aqi, Kind kind) implements Observation {

    /** Whether a reading was measured or forecast. */
    public enum Kind {
        OBSERVED,
        FORECAST
    }

    public AirQualityReading {
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(time, "time");
        Objects.requireNonNull(kind, "kind");
        if (aqi < 0) {
            throw new IllegalArgumentException("an AQI cannot be negative, but was " + aqi);
        }
    }
}
