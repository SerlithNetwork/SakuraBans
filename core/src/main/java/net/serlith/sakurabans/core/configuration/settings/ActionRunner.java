package net.serlith.sakurabans.core.configuration.settings;

/** Who runs the commands of {@code warnings.actions}. */
public enum ActionRunner {
    CONSOLE,
    /** The warning's operator when online on the server that runs them, else the console. */
    OPERATOR
}
