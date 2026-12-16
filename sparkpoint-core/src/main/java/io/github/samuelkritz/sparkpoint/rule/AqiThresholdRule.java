package io.github.samuelkritz.sparkpoint.rule;

import io.github.samuelkritz.sparkpoint.chain.Node;
import io.github.samuelkritz.sparkpoint.geo.GreatCircle;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.ObservationKind;
import io.github.samuelkritz.sparkpoint.status.Assessment;
import io.github.samuelkritz.sparkpoint.status.Status;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed.Unit;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Watches or disrupts a node when the measured AQI there reaches a level.
 *
 * <p>The nearest monitor within range speaks for the node (Sam's decision, 2026-12-13), using its
 * latest reading, even if a farther monitor in range reads worse. With no current reading in range
 * the rule reports missing data rather than calling the node clear: it names the nearest monitor in
 * range whose readings are all past the age limit, if there is one, or else says there is none.
 *
 * <p>A record, so two rules with the same thresholds are equal.
 *
 * @param watchAqi       an AQI at or above this puts the node on WATCH
 * @param disruptionAqi  an AQI at or above this DISRUPTS the node; no lower than the watch level
 * @param monitorRangeKm monitors farther than this from the node are not used
 */
public record AqiThresholdRule(int watchAqi, int disruptionAqi, double monitorRangeKm) implements NodeRule {

    public AqiThresholdRule {
        RuleSupport.requireAqiLevel("watch level", watchAqi);
        RuleSupport.requireAqiLevel("disruption level", disruptionAqi);
        if (watchAqi > disruptionAqi) {
            throw new IllegalArgumentException("the watch level (AQI " + watchAqi
                    + ") cannot be above the disruption level (AQI " + disruptionAqi + ")");
        }
        RuleSupport.requirePositiveKm("monitor range", monitorRangeKm);
    }

    @Override
    public double reachKm() {
        return monitorRangeKm;
    }

    @Override
    public String name() {
        return "air quality";
    }

    @Override
    public Assessment evaluate(Node node, Observations observations) {
        Objects.requireNonNull(node, "node");
        Objects.requireNonNull(observations, "observations");
        Optional<Assessment> unavailable = RuleSupport.ifUnavailable(name(), observations, ObservationKind.MEASURED_AIR_QUALITY);
        if (unavailable.isPresent()) {
            return unavailable.get();
        }
        List<AirQualityReading> nearest = RuleSupport.readingsFromNearestPlace(
                node.location(), observations.airQualityReadings(), Kind.OBSERVED, monitorRangeKm);
        if (nearest.isEmpty()) {
            return noCurrentReading(node, observations);
        }
        AirQualityReading latest = Collections.max(nearest, Comparator.comparing(AirQualityReading::time));
        if (latest.aqi() >= disruptionAqi) {
            return reason(Status.DISRUPTED, latest, disruptionAqi);
        }
        if (latest.aqi() >= watchAqi) {
            return reason(Status.WATCH, latest, watchAqi);
        }
        return RuleSupport.CLEAR;
    }

    private Assessment noCurrentReading(Node node, Observations observations) {
        List<AirQualityReading> outdated = RuleSupport.readingsFromNearestPlace(
                node.location(), observations.outdatedAirQualityReadings(), Kind.OBSERVED, monitorRangeKm);
        if (outdated.isEmpty()) {
            return RuleSupport.missing(name(), "no air monitor within " + RuleSupport.kmText(monitorRangeKm));
        }
        AirQualityReading last = Collections.max(outdated, Comparator.comparing(AirQualityReading::time));
        // To a tenth of a kilometre: closer than that means nothing for a monitor's position.
        double km = Math.round(GreatCircle.distanceKm(node.location(), last.location()) * 10.0) / 10.0;
        return RuleSupport.missing(name(), "the nearest air monitor, " + RuleSupport.kmText(km)
                + " away, last reported at " + last.time() + ", which is older than the age limit");
    }

    private Assessment reason(Status status, AirQualityReading reading, int level) {
        return RuleSupport.because(new ThresholdCrossed(name(), status, reading, reading.aqi(), level, Unit.AQI));
    }
}
