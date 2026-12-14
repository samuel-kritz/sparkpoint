package io.github.samuelkritz.sparkpoint.rule;

import io.github.samuelkritz.sparkpoint.chain.Node;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.status.Assessment;
import io.github.samuelkritz.sparkpoint.status.Status;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed.Unit;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Watches or disrupts a node when the measured AQI there reaches a level.
 *
 * <p>The nearest monitor within range speaks for the node (Sam's decision, 2026-12-13), using its
 * latest reading, even if a farther monitor in range reads worse. With no monitor in range the rule
 * reports missing data rather than calling the node clear.
 */
public final class AqiThresholdRule implements NodeRule {

    private final int watchAqi;
    private final int disruptionAqi;
    private final double monitorRangeKm;

    /**
     * @param watchAqi       an AQI at or above this puts the node on WATCH
     * @param disruptionAqi  an AQI at or above this DISRUPTS the node; no lower than the watch level
     * @param monitorRangeKm monitors farther than this from the node are not used
     */
    public AqiThresholdRule(int watchAqi, int disruptionAqi, double monitorRangeKm) {
        RuleSupport.requireAqiLevel("watch level", watchAqi);
        RuleSupport.requireAqiLevel("disruption level", disruptionAqi);
        if (watchAqi > disruptionAqi) {
            throw new IllegalArgumentException("the watch level (AQI " + watchAqi
                    + ") cannot be above the disruption level (AQI " + disruptionAqi + ")");
        }
        RuleSupport.requirePositiveKm("monitor range", monitorRangeKm);
        this.watchAqi = watchAqi;
        this.disruptionAqi = disruptionAqi;
        this.monitorRangeKm = monitorRangeKm;
    }

    @Override
    public String name() {
        return "air quality";
    }

    @Override
    public Assessment evaluate(Node node, Observations observations) {
        Objects.requireNonNull(node, "node");
        Objects.requireNonNull(observations, "observations");
        List<AirQualityReading> nearest = RuleSupport.readingsFromNearestPlace(
                node.location(), observations.airQualityReadings(), Kind.OBSERVED, monitorRangeKm);
        if (nearest.isEmpty()) {
            return RuleSupport.missing(name(), "no air monitor within " + RuleSupport.kmText(monitorRangeKm));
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

    private Assessment reason(Status status, AirQualityReading reading, int level) {
        return RuleSupport.because(new ThresholdCrossed(name(), status, reading, reading.aqi(), level, Unit.AQI));
    }
}
