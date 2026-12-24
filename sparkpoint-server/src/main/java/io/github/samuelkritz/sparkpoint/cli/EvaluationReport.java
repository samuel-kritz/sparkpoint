package io.github.samuelkritz.sparkpoint.cli;

import io.github.samuelkritz.sparkpoint.propagation.ChainEvaluation;
import io.github.samuelkritz.sparkpoint.propagation.ChainImpact;
import io.github.samuelkritz.sparkpoint.propagation.NodeStatus;
import io.github.samuelkritz.sparkpoint.propagation.RouteStatus;
import io.github.samuelkritz.sparkpoint.status.Assessment;
import io.github.samuelkritz.sparkpoint.status.MissingData;
import io.github.samuelkritz.sparkpoint.status.Reason;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed;
import io.github.samuelkritz.sparkpoint.status.UpstreamDelayed;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;

/**
 * Writes an evaluation as plain text: the chain impact, then a table of nodes, then a table of routes.
 * Each row gives every reason and all missing data, so no node is shown as plainly clear when a rule
 * could not run there.
 */
final class EvaluationReport {

    private static final String NOTHING = "-";

    private EvaluationReport() {}

    static List<String> lines(ChainEvaluation evaluation) {
        List<List<String>> nodes = new ArrayList<>();
        nodes.add(List.of("NODE", "STATUS", "DELAY", "WHY"));
        for (NodeStatus node : evaluation.nodes()) {
            nodes.add(List.of(
                    node.node().id().value(),
                    node.status().name(),
                    hoursOrNothing(node.delayHours()),
                    why(node.assessment())));
        }
        List<List<String>> routes = new ArrayList<>();
        routes.add(List.of("ROUTE", "STATUS", "WHY"));
        for (RouteStatus route : evaluation.routes()) {
            routes.add(List.of(route.route().toString(), route.status().name(), why(route.assessment())));
        }

        List<String> lines = new ArrayList<>();
        lines.add(impact(evaluation.impact()));
        lines.add("");
        lines.addAll(aligned(nodes));
        lines.add("");
        lines.addAll(aligned(routes));
        return lines;
    }

    private static String impact(ChainImpact impact) {
        String line = "IMPACT  " + impact.affected() + " of " + impact.nodes() + " nodes affected ("
                + impact.disrupted() + " disrupted, " + impact.delayed() + " delayed); "
                + impact.watch() + " on watch; " + impact.incomplete() + " with missing data";
        return impact.longestDelayHours().isPresent()
                ? line + "; longest delay " + hoursOrNothing(impact.longestDelayHours())
                : line;
    }

    private static String why(Assessment assessment) {
        List<String> parts = new ArrayList<>();
        for (Reason reason : assessment.reasons()) {
            parts.add(describe(reason));
        }
        for (MissingData missing : assessment.missingData()) {
            parts.add("missing: " + missing.rule() + " (" + missing.what() + ")");
        }
        return parts.isEmpty() ? NOTHING : String.join("; ", parts);
    }

    private static String describe(Reason reason) {
        return switch (reason) {
            case ThresholdCrossed crossed -> crossed.rule() + switch (crossed.unit()) {
                case KILOMETRES -> " " + number(crossed.measured(), 1) + " km (limit "
                        + number(crossed.threshold(), 2) + " km)";
                case AQI -> " AQI " + number(crossed.measured(), 0) + " (limit " + number(crossed.threshold(), 0) + ")";
            };
            case UpstreamDelayed delayed -> switch (delayed.cause()) {
                case UPSTREAM_DISRUPTED -> "upstream " + delayed.route().from() + " disrupted";
                case UPSTREAM_DELAYED -> "upstream " + delayed.route().from() + " delayed";
                case ROUTE_DISRUPTED -> "route " + delayed.route() + " disrupted";
            };
        };
    }

    private static String hoursOrNothing(OptionalDouble hours) {
        return hours.isPresent() ? number(hours.getAsDouble(), 2) + " h" : NOTHING;
    }

    /** A number as a person would write it: rounded, and 72 rather than 72.00. */
    private static String number(double value, int decimals) {
        return BigDecimal.valueOf(value)
                .setScale(decimals, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString();
    }

    /** The rows with every column but the last padded to its widest value, two spaces apart. */
    private static List<String> aligned(List<List<String>> rows) {
        int last = rows.getFirst().size() - 1;
        int[] widths = new int[last];
        for (List<String> row : rows) {
            for (int column = 0; column < last; column++) {
                widths[column] = Math.max(widths[column], row.get(column).length());
            }
        }
        List<String> lines = new ArrayList<>();
        for (List<String> row : rows) {
            StringBuilder line = new StringBuilder();
            for (int column = 0; column < last; column++) {
                String value = row.get(column);
                line.append(value).append(" ".repeat(widths[column] - value.length() + 2));
            }
            lines.add(line.append(row.get(last)).toString());
        }
        return lines;
    }
}
