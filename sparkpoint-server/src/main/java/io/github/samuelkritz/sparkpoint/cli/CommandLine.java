package io.github.samuelkritz.sparkpoint.cli;

import io.github.samuelkritz.sparkpoint.chain.InvalidSupplyChainException;
import io.github.samuelkritz.sparkpoint.chain.SupplyChain;
import io.github.samuelkritz.sparkpoint.chain.SupplyChainXmlReader;
import io.github.samuelkritz.sparkpoint.cli.EvaluateArguments.UsageException;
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
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * The {@code evaluate} command: evaluates a supply chain with a rules file against a recording, at one
 * time, and prints the result as plain text. It needs no network access and no API keys.
 *
 * <p>The exit code says whether the chain could be evaluated, not how it is doing: a disrupted chain
 * still exits with 0. The problems each reader finds in its
 * file or folder are reported together.
 */
public final class CommandLine {

    private static final int EVALUATED = 0;
    private static final int UNUSABLE_FILES = 1;
    private static final int BAD_ARGUMENTS = 2;

    private CommandLine() {}

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    /** Runs the command, printing the report to {@code out} or what is wrong to {@code err}, and gives the exit code. */
    static int run(String[] args, PrintStream out, PrintStream err) {
        EvaluateArguments arguments;
        try {
            arguments = EvaluateArguments.parse(List.of(args));
        } catch (UsageException wrong) {
            err.println(wrong.getMessage());
            EvaluateArguments.USAGE.lines().forEach(err::println);
            return BAD_ARGUMENTS;
        }

        List<String> problems = new ArrayList<>();
        SupplyChain chain = readFile(arguments.chain(), SupplyChainXmlReader::read, problems);
        RuleSet rules = readFile(arguments.rules(), RulesXmlReader::read, problems);
        Recording recording = readRecording(arguments.replay(), problems);
        BoundingBox area = null;
        if (problems.isEmpty()) {
            try {
                area = AreaOfInterest.of(chain, rules);
            } catch (IllegalArgumentException unsupported) {
                problems.add(arguments.chain() + ": " + unsupported.getMessage());
            }
        }
        if (!problems.isEmpty()) {
            problems.forEach(err::println);
            return UNUSABLE_FILES;
        }

        DataSources sources = new DataSources(new ReplayFireSource(recording), new ReplayAirQualitySource(recording));
        Observations observations = sources.fetch(area, arguments.at(), rules.observationAgeLimits());
        // The clock must read the time the observations were fetched for, or the age limits would drop them.
        Clock clock = Clock.fixed(arguments.at(), ZoneOffset.UTC);
        ChainEvaluation evaluation = new ChainEvaluator(rules, clock).evaluate(chain, observations);
        EvaluationReport.lines(evaluation).forEach(out::println);
        return EVALUATED;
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
