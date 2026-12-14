package io.github.samuelkritz.sparkpoint.observation;

import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import java.time.Instant;

/**
 * Something a data source reported at a place and a time. A rule cites one as the evidence for a
 * status, so the user can see exactly what it was reacting to.
 */
public sealed interface Observation permits FireDetection, AirQualityReading {

    /** Where it was observed. */
    GeoPoint location();

    /** When it was observed, or for a forecast, the start of the period it covers. */
    Instant time();
}
