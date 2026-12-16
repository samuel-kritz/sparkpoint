package io.github.samuelkritz.sparkpoint.rule;

import io.github.samuelkritz.sparkpoint.chain.Node;
import io.github.samuelkritz.sparkpoint.geo.GreatCircle;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.ObservationKind;
import io.github.samuelkritz.sparkpoint.status.Assessment;
import io.github.samuelkritz.sparkpoint.status.Status;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed.Unit;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;

/**
 * Watches or disrupts a node when a fire is detected near it.
 *
 * <p>Only the nearest detection at or above the minimum confidence matters: it is the one that
 * decides the status, and it is the one the reason cites. A fire exactly on a radius counts as
 * inside it.
 *
 * <p>A record, so two rules with the same thresholds are equal.
 *
 * @param watchRadiusKm      a fire this close or closer puts the node on WATCH
 * @param disruptionRadiusKm a fire this close or closer DISRUPTS the node; no larger than the watch radius
 * @param minimumConfidence  detections less certain than this are ignored
 */
public record FireProximityRule(double watchRadiusKm, double disruptionRadiusKm, Confidence minimumConfidence)
        implements NodeRule {

    public FireProximityRule {
        RuleSupport.requirePositiveKm("watch radius", watchRadiusKm);
        RuleSupport.requirePositiveKm("disruption radius", disruptionRadiusKm);
        if (watchRadiusKm < disruptionRadiusKm) {
            throw new IllegalArgumentException("the watch radius (" + watchRadiusKm
                    + " km) cannot be smaller than the disruption radius (" + disruptionRadiusKm + " km)");
        }
        Objects.requireNonNull(minimumConfidence, "minimumConfidence");
    }

    @Override
    public double reachKm() {
        return watchRadiusKm;
    }

    @Override
    public String name() {
        return "fire proximity";
    }

    @Override
    public Assessment evaluate(Node node, Observations observations) {
        Objects.requireNonNull(node, "node");
        Objects.requireNonNull(observations, "observations");
        Optional<Assessment> unavailable = RuleSupport.ifUnavailable(name(), observations, ObservationKind.FIRE_DETECTIONS);
        if (unavailable.isPresent()) {
            return unavailable.get();
        }
        return observations.fireDetections().stream()
                .filter(detection -> detection.confidence().compareTo(minimumConfidence) >= 0)
                .map(detection -> new Distance(detection, GreatCircle.distanceKm(node.location(), detection.location())))
                .min(Comparator.comparingDouble(Distance::km))
                .map(this::judge)
                .orElse(RuleSupport.CLEAR);
    }

    private Assessment judge(Distance nearest) {
        if (nearest.km() <= disruptionRadiusKm) {
            return reason(Status.DISRUPTED, nearest, disruptionRadiusKm);
        }
        if (nearest.km() <= watchRadiusKm) {
            return reason(Status.WATCH, nearest, watchRadiusKm);
        }
        return RuleSupport.CLEAR;
    }

    private Assessment reason(Status status, Distance nearest, double radiusKm) {
        return RuleSupport.because(
                new ThresholdCrossed(name(), status, nearest.fire(), nearest.km(), radiusKm, Unit.KILOMETRES));
    }

    private record Distance(FireDetection fire, double km) {}
}
