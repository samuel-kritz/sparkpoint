package io.github.samuelkritz.sparkpoint.rule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RuleSetTest {

    private static final NodeRule FIRE = new FireProximityRule(25.0, 5.0, Confidence.NOMINAL);
    private static final RouteRule ROUTE = new RouteFireProximityRule(5.0, Confidence.NOMINAL);

    @Test
    void keepsItsOwnCopyOfTheRules() {
        List<NodeRule> nodeRules = new ArrayList<>(List.of(FIRE));
        List<RouteRule> routeRules = new ArrayList<>(List.of(ROUTE));
        RuleSet rules = new RuleSet(nodeRules, routeRules);

        nodeRules.clear();
        routeRules.clear();

        assertThat(rules.nodeRules()).containsExactly(FIRE);
        assertThat(rules.routeRules()).containsExactly(ROUTE);
    }

    @Test
    void rejectsMissingLists() {
        assertThatNullPointerException().isThrownBy(() -> new RuleSet(null, List.of(ROUTE)));
        assertThatNullPointerException().isThrownBy(() -> new RuleSet(List.of(FIRE), null));
    }

    @Test
    void reachesAsFarAsItsFarthestLookingRule() {
        RuleSet rules = new RuleSet(
                List.of(FIRE, new AqiThresholdRule(101, 201, 50.0), new AqiForecastRule(101, 100.0)),
                List.of(new RouteFireProximityRule(150.0, Confidence.NOMINAL)));

        assertThat(rules.reachKm()).isEqualTo(150.0);
        assertThat(new RuleSet(List.of(FIRE), List.of(ROUTE)).reachKm()).isEqualTo(25.0);
    }

    @Test
    void reachesNowhereWithNoRules() {
        assertThat(new RuleSet(List.of(), List.of()).reachKm()).isZero();
    }
}
