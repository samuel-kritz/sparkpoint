package io.github.samuelkritz.sparkpoint.cli;

import io.github.samuelkritz.sparkpoint.propagation.ChainEvaluation;
import io.github.samuelkritz.sparkpoint.propagation.ChainImpact;
import io.github.samuelkritz.sparkpoint.propagation.NodeStatus;
import io.github.samuelkritz.sparkpoint.propagation.RouteStatus;
import io.github.samuelkritz.sparkpoint.status.Assessment;
import io.github.samuelkritz.sparkpoint.status.MissingData;
import io.github.samuelkritz.sparkpoint.status.Reason;
import io.github.samuelkritz.sparkpoint.status.Status;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed;
import io.github.samuelkritz.sparkpoint.status.UpstreamDelayed;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;

/**
 * Writes an evaluation, or what changed since an earlier one, as plain text: the chain impact, then a
 * table of nodes, then a table of routes.
 * Each row gives every reason and all missing data, so no node is shown as plainly clear when a rule
 * could not run there.
 */
final class EvaluationReport {

    private static final String NOTHING = "-";
    private static final List<String> NODE_COLUMNS = List.of("NODE", "STATUS", "DELAY", "WHY");
    private static final List<String> ROUTE_COLUMNS = List.of("ROUTE", "STATUS", "WHY");

    private EvaluationReport() {}

    /** The whole chain. */
    static List<String> lines(ChainEvaluation evaluation) {
        List<List<String>> nodes = new ArrayList<>();
        for (NodeStatus node : evaluation.nodes()) {
            nodes.add(row(node, node.status().name()));
        }
        List<List<String>> routes = new ArrayList<>();
        for (RouteStatus route : evaluation.routes()) {
            routes.add(row(route, route.status().name()));
        }
        List<String> lines = new ArrayList<>();
        lines.add(impact(evaluation.impact()));
        addTable(lines, NODE_COLUMNS, nodes);
        addTable(lines, ROUTE_COLUMNS, routes);
        return lines;
    }

    /**
     * The chain impact and only the nodes and routes that changed between two evaluations of the same
     * chain, which list them in the same order, or nothing if none did. A row whose status is the same in both has no arrow: its reasons or
     * missing data changed.
     */
    static List<String> changes(ChainEvaluation before, ChainEvaluation now) {
        List<List<String>> nodes = new ArrayList<>();
        for (int i = 0; i < now.nodes().size(); i++) {
            NodeStatus node = now.nodes().get(i);
            Assessment earlier = before.nodes().get(i).assessment();
            if (AssessmentChange.between(earlier, node.assessment())) {
                nodes.add(row(node, statusCell(earlier.status(), node.status())));
            }
        }
        List<List<String>> routes = new ArrayList<>();
        for (int i = 0; i < now.routes().size(); i++) {
            RouteStatus route = now.routes().get(i);
            Assessment earlier = before.routes().get(i).assessment();
            if (AssessmentChange.between(earlier, route.assessment())) {
                routes.add(row(route, statusCell(earlier.status(), route.status())));
            }
        }
        List<String> lines = new ArrayList<>();
        if (!nodes.isEmpty()) {
            addTable(lines, NODE_COLUMNS, nodes);
        }
        if (!routes.isEmpty()) {
            addTable(lines, ROUTE_COLUMNS, routes);
        }
        if (!lines.isEmpty()) {
            lines.addFirst(impact(now.impact()));
        }
        return lines;
    }

    private static String statusCell(Status before, Status now) {
        return before == now ? now.name() : before + " -> " + now;
    }

    private static List<String> row(NodeStatus node, String status) {
        return List.of(node.node().id().value(), status, hoursOrNothing(node.delayHours()), why(node.assessment()));
    }

    private static List<String> row(RouteStatus route, String status) {
        return List.of(route.route().toString(), status, why(route.assessment()));
    }

    private static void addTable(List<String> lines, List<String> header, List<List<String>> rows) {
        List<List<String>> table = new ArrayList<>();
        table.add(header);
        table.addAll(rows);
        lines.add("");
        lines.addAll(aligned(table));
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
                case KILOMETRES -> " " + number(crossed.measured(), 1) + " km (" + level(crossed) + " within "
                        + number(crossed.threshold(), 2) + " km)";
                case AQI -> " AQI " + number(crossed.measured(), 0) + " (" + level(crossed) + " from "
                        + number(crossed.threshold(), 0) + ")";
            };
            case UpstreamDelayed delayed -> switch (delayed.cause()) {
                case UPSTREAM_DISRUPTED -> "upstream " + delayed.route().from() + " disrupted";
                case UPSTREAM_DELAYED -> "upstream " + delayed.route().from() + " delayed";
                case ROUTE_DISRUPTED -> "route " + delayed.route() + " disrupted";
            };
        };
    }

    /** Which of a rule's levels was crossed: watch or disrupted. */
    private static String level(ThresholdCrossed crossed) {
        return crossed.status().name().toLowerCase(Locale.ROOT);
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
