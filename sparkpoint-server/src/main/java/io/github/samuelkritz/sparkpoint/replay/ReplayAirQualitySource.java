package io.github.samuelkritz.sparkpoint.replay;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.source.AirQualitySource;
import io.github.samuelkritz.sparkpoint.source.SourceResult;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Fetched;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Unavailable;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Answers measured and forecast air quality from a recording. A request that reaches outside the
 * recording's area or span, even partly, is answered unavailable, and so are forecasts from a recording
 * that has none.
 */
public final class ReplayAirQualitySource implements AirQualitySource {

    /** How long a forecast lasts from its time, the start of the day it forecasts. */
    private static final Duration FORECAST_DAY = Duration.ofDays(1);

    private final Recording recording;

    public ReplayAirQualitySource(Recording recording) {
        this.recording = Objects.requireNonNull(recording, "recording");
    }

    @Override
    public SourceResult<AirQualityReading> measured(BoundingBox area, Instant from, Instant to) {
        Objects.requireNonNull(area, "area");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        return recording.whyNotCovering(area, from, to)
                .<SourceResult<AirQualityReading>>map(Unavailable::new)
                .orElseGet(() -> new Fetched<>(recording.airQualityReadings().stream()
                        .filter(reading -> reading.kind() == Kind.OBSERVED)
                        .filter(reading -> area.contains(reading.location()))
                        .filter(reading -> !reading.time().isBefore(from) && !reading.time().isAfter(to))
                        .toList()));
    }

    @Override
    public SourceResult<AirQualityReading> forecasts(BoundingBox area, Instant at) {
        Objects.requireNonNull(area, "area");
        Objects.requireNonNull(at, "at");
        if (!recording.forecastsRecorded()) {
            return new Unavailable<>("the recording has no air-quality forecasts");
        }
        return recording.whyNotCovering(area, at, at)
                .<SourceResult<AirQualityReading>>map(Unavailable::new)
                .orElseGet(() -> new Fetched<>(recording.airQualityReadings().stream()
                        .filter(reading -> reading.kind() == Kind.FORECAST)
                        .filter(reading -> area.contains(reading.location()))
                        .filter(reading -> at.isBefore(reading.time().plus(FORECAST_DAY)))
                        .toList()));
    }
}
