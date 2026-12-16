package io.github.samuelkritz.sparkpoint.replay;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.Observation;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Stored observations for one area and time span, so the system can run without network access or
 * API keys. A recording only speaks for what it covers: asked about anything outside its area or span,
 * the replay sources answer unavailable rather than claiming nothing was there.
 *
 * @param area               the area the recording covers, edges included
 * @param from               the start of the span it covers, included
 * @param to                 the end of the span it covers, included
 * @param forecastsRecorded  whether air-quality forecasts were recorded. If not, the replay answers
 *                           forecasts unavailable, so the forecast rule reports missing data instead
 *                           of finding no forecast nearby
 * @param fireDetections     every fire detection recorded, all inside the area and span
 * @param airQualityReadings every air-quality reading recorded, measured and forecast, all inside the
 *                           area; measured ones also inside the span
 */
public record Recording(
        BoundingBox area,
        Instant from,
        Instant to,
        boolean forecastsRecorded,
        List<FireDetection> fireDetections,
        List<AirQualityReading> airQualityReadings) {

    /**
     * @throws IllegalArgumentException if the span ends before it starts, or an observation is outside
     *     the area or span
     */
    public Recording {
        Objects.requireNonNull(area, "area");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        fireDetections = List.copyOf(Objects.requireNonNull(fireDetections, "fireDetections"));
        airQualityReadings = List.copyOf(Objects.requireNonNull(airQualityReadings, "airQualityReadings"));
        if (to.isBefore(from)) {
            throw new IllegalArgumentException(
                    "a recording's span cannot end (" + to + ") before it starts (" + from + ")");
        }
        for (FireDetection fire : fireDetections) {
            requireInsideArea(area, "fire detection", fire);
            requireInsideSpan(from, to, "fire detection", fire);
        }
        for (AirQualityReading reading : airQualityReadings) {
            requireInsideArea(area, "air-quality reading", reading);
            switch (reading.kind()) {
                case OBSERVED -> requireInsideSpan(from, to, "air-quality reading", reading);
                // A forecast's time is the start of its day, which may come before the span it covers.
                case FORECAST -> {
                    if (!forecastsRecorded) {
                        throw new IllegalArgumentException(
                                "the recording says no forecasts were recorded, but it holds " + reading);
                    }
                }
            }
        }
    }

    private static void requireInsideArea(BoundingBox area, String what, Observation observation) {
        if (!area.contains(observation.location())) {
            throw new IllegalArgumentException(what + " " + observation + " is outside the recording's area");
        }
    }

    private static void requireInsideSpan(Instant from, Instant to, String what, Observation observation) {
        if (!within(from, to, observation.time())) {
            throw new IllegalArgumentException(what + " " + observation + " is outside the recording's span");
        }
    }

    /** Whether {@code time} is from {@code from} to {@code to}, both included. */
    static boolean within(Instant from, Instant to, Instant time) {
        return !time.isBefore(from) && !time.isAfter(to);
    }

    /** Why the recording cannot answer for this area and span, or empty if it covers all of them. */
    Optional<String> whyNotCovering(BoundingBox asked, Instant askedFrom, Instant askedTo) {
        boolean coversArea = area.contains(new GeoPoint(asked.south(), asked.west()))
                && area.contains(new GeoPoint(asked.north(), asked.east()));
        if (!coversArea) {
            return Optional.of("the recording covers " + describe(area) + ", which is not all of the area asked for ("
                    + describe(asked) + ")");
        }
        if (askedFrom.isBefore(from) || askedTo.isAfter(to)) {
            return Optional.of("the recording covers " + from + " to " + to + ", which is not all of the time asked for ("
                    + askedFrom + " to " + askedTo + ")");
        }
        return Optional.empty();
    }

    private static String describe(BoundingBox box) {
        return "latitude " + box.south() + " to " + box.north() + " and longitude " + box.west() + " to " + box.east();
    }
}
