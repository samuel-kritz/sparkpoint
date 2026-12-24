package io.github.samuelkritz.sparkpoint.cli;

/** The arguments do not make a command. The message says what is wrong, for the user. */
final class UsageException extends Exception {

    private static final long serialVersionUID = 1L;

    UsageException(String problem) {
        super(problem);
    }
}
