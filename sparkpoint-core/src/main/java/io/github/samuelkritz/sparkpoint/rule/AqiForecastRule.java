package io.github.samuelkritz.sparkpoint.rule;

import io.github.samuelkritz.sparkpoint.chain.Node;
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
 * Puts a node on WATCH when the AQI forecast near it reaches a level. A forecast never disrupts.
 *
 * <p>The nearest forecast area within range speaks for the node. If it has forecasts for several
 * days, the worst one counts: any of them reaching the level is worth watching.
 *
 * <p>A record, so two rules with the same thresholds are equal.
 *
 * @param watchAqi        a forecast AQI at or above this puts the node on WATCH
 * @param forecastRangeKm forecast areas farther than this from the node are not used
 */
public record AqiForecastRule(int watchAqi, double forecastRangeKm) implements NodeRule {

    public AqiForecastRule {
        RuleSupport.requireAqiLevel("watch level", watchAqi);
        RuleSupport.requirePositiveKm("forecast range", forecastRangeKm);
    }

    @Override
    public double reachKm() {
        return forecastRangeKm;
    }

    @Override
    public String name() {
        return "air quality forecast";
    }

    @Override
    public Assessment evaluate(Node node, Observations observations) {
        Objects.requireNonNull(node, "node");
        Objects.requireNonNull(observations, "observations");
        Optional<Assessment> unavailable = RuleSupport.ifUnavailable(name(), observations, ObservationKind.AIR_QUALITY_FORECASTS);
        if (unavailable.isPresent()) {
            return unavailable.get();
        }
        List<AirQualityReading> nearest = RuleSupport.readingsFromNearestPlace(
                node.location(), observations.airQualityReadings(), Kind.FORECAST, forecastRangeKm);
        if (nearest.isEmpty()) {
            return RuleSupport.missing(
                    name(), "no air-quality forecast within " + RuleSupport.kmText(forecastRangeKm));
        }
        AirQualityReading worst = Collections.max(nearest, Comparator.comparingInt(AirQualityReading::aqi));
        if (worst.aqi() >= watchAqi) {
            return RuleSupport.because(
                    new ThresholdCrossed(name(), Status.WATCH, worst, worst.aqi(), watchAqi, Unit.AQI));
        }
        return RuleSupport.CLEAR;
    }
}
