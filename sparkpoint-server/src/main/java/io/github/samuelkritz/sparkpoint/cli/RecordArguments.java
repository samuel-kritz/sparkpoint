package io.github.samuelkritz.sparkpoint.cli;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * What the user asked {@code record} to do.
 *
 * @param fires the FIRMS yearly files, one per satellite
 * @param air   the folder of AirNow hourly files
 * @param area  the area to record
 * @param from  the start of the span to record
 * @param to    the end of the span to record
 * @param out   the folder to write the recording to
 */
record RecordArguments(List<Path> fires, Path air, BoundingBox area, Instant from, Instant to, Path out) {

    /** Reads the words after {@code record}. */
    static RecordArguments parse(List<String> args) throws UsageException {
        Options options = Options.read(args, List.of("--fires", "--air", "--area", "--from", "--to", "--out"));
        options.requireNoFileOutsideOptions();
        List<Path> fires = new ArrayList<>();
        for (String file : options.all("--fires")) {
            fires.add(Options.pathOf(file));
        }
        RecordArguments arguments = new RecordArguments(
                fires, options.path("--air"), area(options.only("--area")), options.time("--from"), options.time("--to"),
                options.path("--out"));
        if (arguments.to.isBefore(arguments.from)) {
            throw new UsageException("--to cannot be before --from");
        }
        return arguments;
    }

    private static BoundingBox area(String value) throws UsageException {
        String[] edges = value.split(",", -1);
        try {
            if (edges.length == 4) {
                return new BoundingBox(
                        Double.parseDouble(edges[0]),
                        Double.parseDouble(edges[1]),
                        Double.parseDouble(edges[2]),
                        Double.parseDouble(edges[3]));
            }
        } catch (NumberFormatException notANumber) {
            // Reported below, the same as the wrong number of edges.
        } catch (IllegalArgumentException impossible) {
            throw new UsageException("--area: " + impossible.getMessage());
        }
        throw new UsageException("--area must be south,west,north,east in degrees, such as 39.5,-122.2,40.0,-121.5, but was \""
                + value + "\"");
    }
}
