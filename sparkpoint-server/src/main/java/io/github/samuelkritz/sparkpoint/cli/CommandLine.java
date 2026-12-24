package io.github.samuelkritz.sparkpoint.cli;

import io.github.samuelkritz.sparkpoint.chain.InvalidSupplyChainException;
import io.github.samuelkritz.sparkpoint.chain.SupplyChain;
import io.github.samuelkritz.sparkpoint.chain.SupplyChainXmlReader;
import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.propagation.ChainEvaluation;
import io.github.samuelkritz.sparkpoint.propagation.ChainEvaluator;
import io.github.samuelkritz.sparkpoint.replay.InvalidRecordingException;
import io.github.samuelkritz.sparkpoint.replay.Recording;
import io.github.samuelkritz.sparkpoint.replay.RecordingReader;
import io.github.samuelkritz.sparkpoint.replay.ReplayAirQualitySource;
import io.github.samuelkritz.sparkpoint.replay.ReplayFireSource;
import io.github.samuelkritz.sparkpoint.rule.InvalidRulesException;
import io.github.samuelkritz.sparkpoint.rule.Observations;
import io.github.samuelkritz.sparkpoint.rule.RuleSet;
import io.github.samuelkritz.sparkpoint.rule.RulesXmlReader;
import io.github.samuelkritz.sparkpoint.source.AreaOfInterest;
import io.github.samuelkritz.sparkpoint.source.DataSources;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * The command line. {@code evaluate} evaluates a supply chain with a rules file against a recording, at
 * one time, and prints the result as plain text. {@code timeline} does so at regular steps through the
 * recording and prints only what changed at each. Neither needs network access or API keys.
 * {@code record} makes a recording from public bulk files (see {@link RecordCommand}).
 *
 * <p>The exit code says whether the command could do its work, not how the chain is doing: a disrupted
 * chain still exits with 0. The problems each reader finds in its file or folder are reported together.
 */
public final class CommandLine {

    private static final int DONE = 0;
    private static final int UNUSABLE_FILES = 1;
    private static final int BAD_ARGUMENTS = 2;

    private static final String USAGE = """
            usage: evaluate <chain.xml> --rules <rules.xml> --replay <recording folder> --at <time>
                   timeline <chain.xml> --rules <rules.xml> --replay <recording folder>
                            --from <time> --to <time> --every <interval>
                   record --fires <FIRMS file> [--fires <FIRMS file> ...] --air <AirNow folder>
                          [--forecasts <AirNow forecast folder>]
                          --area <south,west,north,east> --from <time> --to <time> --out <new folder>
                   <time> is in UTC, such as 2024-07-25T19:00:00Z
                   <interval> is in hours or minutes, such as 3h or 30m""";

    private CommandLine() {}

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    /** Runs the command, printing its result to {@code out} or what is wrong to {@code err}, and gives the exit code. */
    static int run(String[] args, PrintStream out, PrintStream err) {
        try {
            if (args.length == 0) {
                throw new UsageException("no command given");
            }
            List<String> rest = List.of(args).subList(1, args.length);
            boolean done = switch (args[0]) {
                case "evaluate" -> evaluate(EvaluateArguments.parse(rest), out, err);
                case "timeline" -> timeline(TimelineArguments.parse(rest), out, err);
                case "record" -> RecordCommand.run(RecordArguments.parse(rest), out, err);
                default -> throw new UsageException("unknown command \"" + args[0] + "\"");
            };
            return done ? DONE : UNUSABLE_FILES;
        } catch (UsageException wrong) {
            err.println(wrong.getMessage());
            USAGE.lines().forEach(err::println);
            return BAD_ARGUMENTS;
        }
    }

    /** Whether the chain could be evaluated; if not, {@code err} has been told why. */
    private static boolean evaluate(EvaluateArguments arguments, PrintStream out, PrintStream err) {
        ReplayedChain replayed = read(arguments.chain(), arguments.rules(), arguments.replay(), err);
        if (replayed == null) {
            return false;
        }
        EvaluationReport.lines(replayed.evaluateAt(arguments.at())).forEach(out::println);
        return true;
    }

    /** Whether the chain could be evaluated; if not, {@code err} has been told why. */
    private static boolean timeline(TimelineArguments arguments, PrintStream out, PrintStream err) {
        ReplayedChain replayed = read(arguments.chain(), arguments.rules(), arguments.replay(), err);
        if (replayed == null) {
            return false;
        }
        Instant at = arguments.from();
        ChainEvaluation before = replayed.evaluateAt(at);
        printStep(at, EvaluationReport.lines(before), out);
        int steps = 1;
        int withChanges = 0;
        for (Instant next = at.plus(arguments.every()); !next.isAfter(arguments.to()); next = next.plus(arguments.every())) {
            at = next;
            steps++;
            ChainEvaluation now = replayed.evaluateAt(at);
            List<String> changes = EvaluationReport.changes(before, now);
            if (!changes.isEmpty()) {
                withChanges++;
                printStep(at, changes, out);
            }
            before = now;
        }
        out.println("END  " + steps + " steps, the last at " + at + "; " + withChanges + " with changes");
        return true;
    }

    private static void printStep(Instant at, List<String> lines, PrintStream out) {
        out.println(at);
        lines.forEach(out::println);
        out.println();
    }

    /** A chain with the rules and the recording to evaluate it with, all known to be usable. */
    private record ReplayedChain(SupplyChain chain, RuleSet rules, BoundingBox area, DataSources sources) {

        ChainEvaluation evaluateAt(Instant at) {
            Observations observations = sources.fetch(area, at, rules.observationAgeLimits());
            // The clock must read the time the observations were fetched for, or the age limits would drop them.
            return new ChainEvaluator(rules, Clock.fixed(at, ZoneOffset.UTC)).evaluate(chain, observations);
        }
    }

    /** What the three inputs hold, or null if any cannot be used; then {@code err} has been told why. */
    private static ReplayedChain read(Path chainFile, Path rulesFile, Path replay, PrintStream err) {
        List<String> problems = new ArrayList<>();
        SupplyChain chain = readFile(chainFile, SupplyChainXmlReader::read, problems);
        RuleSet rules = readFile(rulesFile, RulesXmlReader::read, problems);
        Recording recording = readRecording(replay, problems);
        BoundingBox area = null;
        if (problems.isEmpty()) {
            try {
                area = AreaOfInterest.of(chain, rules);
            } catch (IllegalArgumentException unsupported) {
                problems.add(chainFile + ": " + unsupported.getMessage());
            }
        }
        if (!problems.isEmpty()) {
            problems.forEach(err::println);
            return null;
        }

        DataSources sources = new DataSources(new ReplayFireSource(recording), new ReplayAirQualitySource(recording));
        return new ReplayedChain(chain, rules, area, sources);
    }

    /** What the file holds, or null if it cannot be used; then {@code problems} says why. */
    private static <T> T readFile(Path file, Function<InputStream, T> reader, List<String> problems) {
        if (Files.notExists(file)) {
            problems.add(file + ": no such file");
            return null;
        }
        if (Files.isDirectory(file)) {
            problems.add(file + ": is a folder, not a file");
            return null;
        }
        try (InputStream content = Files.newInputStream(file)) {
            return reader.apply(content);
        } catch (InvalidSupplyChainException invalid) {
            addAll(problems, file, invalid.problems());
        } catch (InvalidRulesException invalid) {
            addAll(problems, file, invalid.problems());
        } catch (UncheckedIOException unreadable) {
            problems.add(file + ": could not be read (" + unreadable.getCause() + ")");
        } catch (IOException unreadable) {
            problems.add(file + ": could not be read (" + unreadable + ")");
        }
        return null;
    }

    /** The recording, or null if it cannot be used; then {@code problems} says why. */
    private static Recording readRecording(Path folder, List<String> problems) {
        if (!Files.isDirectory(folder)) {
            problems.add(folder + (Files.exists(folder) ? ": is a file, not a recording folder" : ": no such folder"));
            return null;
        }
        try {
            return RecordingReader.read(folder);
        } catch (InvalidRecordingException invalid) {
            addAll(problems, folder, invalid.problems());
        } catch (UncheckedIOException unreadable) {
            problems.add(folder + ": could not be read (" + unreadable.getCause() + ")");
        }
        return null;
    }

    private static void addAll(List<String> problems, Path where, List<String> found) {
        found.forEach(problem -> problems.add(where + ": " + problem));
    }
}
