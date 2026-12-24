package io.github.samuelkritz.sparkpoint.replay;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.Observation;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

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
 * @param airQualityReadings every measured air-quality reading recorded, all inside the area and span
 * @param forecasts          every air-quality forecast recorded, all inside the area. The same day may
 *                           be forecast several times, each with its own issue time
 */
public record Recording(
        BoundingBox area,
        Instant from,
        Instant to,
        boolean forecastsRecorded,
        List<FireDetection> fireDetections,
        List<AirQualityReading> airQualityReadings,
        List<IssuedForecast> forecasts) {

    /**
     * @throws IllegalArgumentException if the span ends before it starts, or an observation is outside
     *     the area or span, or a list holds something that does not belong in it
     */
    public Recording {
        Objects.requireNonNull(area, "area");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        fireDetections = List.copyOf(Objects.requireNonNull(fireDetections, "fireDetections"));
        airQualityReadings = List.copyOf(Objects.requireNonNull(airQualityReadings, "airQualityReadings"));
        forecasts = List.copyOf(Objects.requireNonNull(forecasts, "forecasts"));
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
            requireInsideSpan(from, to, "air-quality reading", reading);
            if (reading.kind() != Kind.OBSERVED) {
                throw new IllegalArgumentException("a forecast needs an issue time, but " + reading + " has none");
            }
        }
        // A forecast's time is the start of its day, and it may have been issued days earlier, so
        // neither has to be inside the span.
        Set<IssuedPlaceAndDay> known = new HashSet<>();
        for (IssuedForecast issued : forecasts) {
            requireInsideArea(area, "air-quality forecast", issued.forecast());
            if (!forecastsRecorded) {
                throw new IllegalArgumentException(
                        "the recording says no forecasts were recorded, but it holds " + issued.forecast());
            }
            if (!known.add(new IssuedPlaceAndDay(
                    issued.issued(), issued.forecast().location(), issued.forecast().time()))) {
                throw new IllegalArgumentException(
                        "two forecasts for the same place and day were issued at the same time: " + issued);
            }
        }
    }

    private record IssuedPlaceAndDay(Instant issued, GeoPoint place, Instant dayStart) {}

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
