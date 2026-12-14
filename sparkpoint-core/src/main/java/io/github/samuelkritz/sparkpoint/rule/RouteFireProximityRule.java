package io.github.samuelkritz.sparkpoint.rule;

import io.github.samuelkritz.sparkpoint.chain.Node;
import io.github.samuelkritz.sparkpoint.geo.GreatCircle;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.status.Assessment;
import io.github.samuelkritz.sparkpoint.status.Status;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed.Unit;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed;
import java.util.Comparator;
import java.util.Objects;

/**
 * Disrupts a route when a fire is detected within a corridor around it. The route is the straight
 * great-circle line between its two nodes, not the road (see DESIGN.md section 2).
 *
 * <p>Only the nearest detection at or above the minimum confidence matters, and a fire exactly on
 * the corridor's edge counts as inside it. There is no watch level: PLAN.md section 3 gives routes
 * one corridor.
 */
public final class RouteFireProximityRule implements RouteRule {

    private final double corridorKm;
    private final Confidence minimumConfidence;

    /**
     * @param corridorKm        a fire this close to the route or closer DISRUPTS it
     * @param minimumConfidence detections less certain than this are ignored
     */
    public RouteFireProximityRule(double corridorKm, Confidence minimumConfidence) {
        RuleSupport.requirePositiveKm("corridor", corridorKm);
        this.corridorKm = corridorKm;
        this.minimumConfidence = Objects.requireNonNull(minimumConfidence, "minimumConfidence");
    }

    @Override
    public String name() {
        return "route fire proximity";
    }

    @Override
    public Assessment evaluate(Node from, Node to, Observations observations) {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(observations, "observations");
        return observations.fireDetections().stream()
                .filter(detection -> detection.confidence().compareTo(minimumConfidence) >= 0)
                .map(detection -> new Distance(
                        detection,
                        GreatCircle.distanceToSegmentKm(detection.location(), from.location(), to.location())))
                .min(Comparator.comparingDouble(Distance::km))
                .filter(nearest -> nearest.km() <= corridorKm)
                .map(nearest -> RuleSupport.because(new ThresholdCrossed(
                        name(), Status.DISRUPTED, nearest.fire(), nearest.km(), corridorKm, Unit.KILOMETRES)))
                .orElse(RuleSupport.CLEAR);
    }

    private record Distance(FireDetection fire, double km) {}
}
