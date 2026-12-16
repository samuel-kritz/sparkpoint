package io.github.samuelkritz.sparkpoint.rule;

import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.ObservationKind;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Everything the rules may look at in one evaluation. The rules judge only what they are given:
 * leaving out observations that are too old is done before them, by {@link ObservationAgeLimits}.
 *
 * <p>A kind of observation that a data source could not supply is listed in {@code unavailable}
 * with the reason, and then there are none of that kind. The rules report it as missing data,
 * never as clear.
 *
 * @param fireDetections             satellite fire detections, in any order
 * @param airQualityReadings         measured and forecast AQI readings, in any order
 * @param outdatedAirQualityReadings measured readings left out for being older than the age limit,
 *                                   kept so a rule can say a monitor has not reported lately rather
 *                                   than that there is none
 * @param unavailable                the kinds a data source could not supply, each with the reason
 */
public record Observations(
        List<FireDetection> fireDetections,
        List<AirQualityReading> airQualityReadings,
        List<AirQualityReading> outdatedAirQualityReadings,
        Map<ObservationKind, String> unavailable) {

    public Observations {
        fireDetections = List.copyOf(Objects.requireNonNull(fireDetections, "fireDetections"));
        airQualityReadings = List.copyOf(Objects.requireNonNull(airQualityReadings, "airQualityReadings"));
        outdatedAirQualityReadings =
                List.copyOf(Objects.requireNonNull(outdatedAirQualityReadings, "outdatedAirQualityReadings"));
        unavailable = Map.copyOf(Objects.requireNonNull(unavailable, "unavailable"));

        if (outdatedAirQualityReadings.stream().anyMatch(reading -> reading.kind() != Kind.OBSERVED)) {
            throw new IllegalArgumentException("only measured readings are kept as outdated, but a forecast was given");
        }
        for (Map.Entry<ObservationKind, String> entry : unavailable.entrySet()) {
            ObservationKind kind = entry.getKey();
            if (entry.getValue().isBlank()) {
                throw new IllegalArgumentException(
                        "an unavailable kind needs a reason, but " + kind.words() + " had none");
            }
            boolean anyOfKind = switch (kind) {
                case FIRE_DETECTIONS -> !fireDetections.isEmpty();
                case MEASURED_AIR_QUALITY -> !outdatedAirQualityReadings.isEmpty()
                        || airQualityReadings.stream().anyMatch(reading -> reading.kind() == Kind.OBSERVED);
                case AIR_QUALITY_FORECASTS ->
                    airQualityReadings.stream().anyMatch(reading -> reading.kind() == Kind.FORECAST);
            };
            if (anyOfKind) {
                throw new IllegalArgumentException(
                        kind.words() + " " + kind.was() + " unavailable, so there cannot be any");
            }
        }
    }

    /** Observations where every kind was available and nothing has been left out for age. */
    public Observations(List<FireDetection> fireDetections, List<AirQualityReading> airQualityReadings) {
        this(fireDetections, airQualityReadings, List.of(), Map.of());
    }

    /** Why a data source could not supply this kind, or empty if it could. */
    public Optional<String> whyUnavailable(ObservationKind kind) {
        return Optional.ofNullable(unavailable.get(Objects.requireNonNull(kind, "kind")));
    }
}
