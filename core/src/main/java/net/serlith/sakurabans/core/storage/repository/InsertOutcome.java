package net.serlith.sakurabans.core.storage.repository;

import net.serlith.sakurabans.api.model.Punishment;
import org.jspecify.annotations.Nullable;

public sealed interface InsertOutcome {

    /**
     * {@code activeWarnings}: for a warning of an account, how many active warnings the account
     * has with this one, counted in the transaction that stored it.
     */
    record Inserted(Punishment punishment, @Nullable Punishment superseded,
            @Nullable Long activeWarnings) implements InsertOutcome {
    }

    record Rejected(Punishment existing) implements InsertOutcome {
    }

    record Protected(Punishment existing) implements InsertOutcome {
    }

    record StepChanged(int step) implements InsertOutcome {
    }

}
