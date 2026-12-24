package io.github.samuelkritz.sparkpoint.cli;

import io.github.samuelkritz.sparkpoint.recorder.InvalidBulkFilesException;
import io.github.samuelkritz.sparkpoint.recorder.Recorder;
import io.github.samuelkritz.sparkpoint.replay.Recording;
import io.github.samuelkritz.sparkpoint.replay.RecordingWriter;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;

/**
 * The {@code record} command: makes a recording from bulk files already on disk and writes it to a new
 * folder. It downloads nothing.
 */
final class RecordCommand {

    private RecordCommand() {}

    /** Whether the recording was made; if not, {@code err} has been told why. */
    static boolean run(RecordArguments arguments, PrintStream out, PrintStream err) {
        if (Files.exists(arguments.out())) {
            err.println(arguments.out() + ": already exists; give a new folder for the recording");
            return false;
        }
        try {
            Recording recording = Recorder.record(
                    arguments.fires(), arguments.air(), arguments.forecasts(), arguments.area(), arguments.from(),
                    arguments.to());
            RecordingWriter.write(recording, arguments.out());
            out.println("recorded " + recording.fireDetections().size() + " fire detections, "
                    + recording.airQualityReadings().size() + " air-quality readings and "
                    + (recording.forecastsRecorded() ? recording.forecasts().size() : "no") + " forecasts in " + arguments.out());
            return true;
        } catch (InvalidBulkFilesException invalid) {
            invalid.problems().forEach(err::println);
        } catch (UncheckedIOException failed) {
            err.println(failed.getMessage());
        }
        return false;
    }
}
