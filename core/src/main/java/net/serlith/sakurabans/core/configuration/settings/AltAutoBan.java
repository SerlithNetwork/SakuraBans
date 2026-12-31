package net.serlith.sakurabans.core.configuration.settings;

public enum AltAutoBan {
    DISABLED,
    ON_BAN,
    ON_JOIN,
    ON_JOIN_LINKED;

    /** Whether an account that a ban of someone else's address turns away is banned itself. */
    public boolean bansOnDeniedJoin() {
        return this == ON_JOIN || this == ON_JOIN_LINKED;
    }
}
