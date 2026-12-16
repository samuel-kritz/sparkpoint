package io.github.samuelkritz.sparkpoint.rule;

import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.geo.GreatCircle;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.ObservationKind;
import io.github.samuelkritz.sparkpoint.status.Assessment;
import io.github.samuelkritz.sparkpoint.status.MissingData;
import io.github.samuelkritz.sparkpoint.status.Reason;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Small helpers shared by the rules: checking thresholds and building results. */
final class RuleSupport {

    static final Assessment CLEAR = new Assessment(List.of(), List.of());

    private RuleSupport() {}

    static Assessment because(Reason reason) {
        return new Assessment(List.of(reason), List.of());
    }

    static Assessment missing(String rule, String what) {
        return new Assessment(List.of(), List.of(new MissingData(rule, what)));
    }

    /**
     * Missing data for {@code rule} if a data source could not supply {@code kind}; empty if it
     * could. A rule that needs that kind reports this instead of judging, so a node nobody could
     * see into is never called clear.
     */
    static Optional<Assessment> ifUnavailable(String rule, Observations observations, ObservationKind kind) {
        return observations.whyUnavailable(kind).map(reason ->
                missing(rule, kind.words() + " " + kind.was() + " unavailable: " + reason));
    }

    static void requirePositiveKm(String name, double km) {
        // Negated so that NaN, which fails every comparison, is rejected too.
        if (!(km > 0.0 && km < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException(
                    "the " + name + " must be a positive number of kilometres, but was " + km);
        }
    }

    static void requireAqiLevel(String name, int aqi) {
        if (aqi < 0) {
            throw new IllegalArgumentException("an AQI level cannot be negative, but the " + name + " was " + aqi);
        }
    }

    /**
     * The readings of one kind from the monitor or forecast area nearest {@code place}, if it is within
     * {@code rangeKm}; otherwise none. A monitor's readings share its location, so this returns all of
     * them (several hours, or several forecast days) for the caller to choose from.
     */
    static List<AirQualityReading> readingsFromNearestPlace(
            GeoPoint place, List<AirQualityReading> readings, Kind kind, double rangeKm) {
        List<AirQualityReading> ofKind =
                readings.stream().filter(reading -> reading.kind() == kind).toList();
        return ofKind.stream()
                .min(Comparator.comparingDouble(reading -> GreatCircle.distanceKm(place, reading.location())))
                .filter(nearest -> GreatCircle.distanceKm(place, nearest.location()) <= rangeKm)
                .map(nearest -> ofKind.stream()
                        .filter(reading -> reading.location().equals(nearest.location()))
                        .toList())
                .orElse(List.of());
    }

    /** A distance as a person would write it: 50 rather than 50.0, but 12.5 kept as it is. */
    static String kmText(double km) {
        return BigDecimal.valueOf(km).stripTrailingZeros().toPlainString() + " km";
    }
}
