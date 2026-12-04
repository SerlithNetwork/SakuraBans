package net.serlith.sakurabans.core.model;

import com.google.common.base.Preconditions;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.punish.PunishResult;
import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.util.Optional;

public final class SakuraPunishResult {

    private SakuraPunishResult() {
    }

    /**
     * What the staff member asked for when their limit shortened the punishment
     * ({@code reduce-to-limit}); {@code askedOrNull} is null for a permanent one.
     */
    public record Shortened(@Nullable Duration askedOrNull) {
    }

    /** {@code shortenedOrNull}: set when the limit of the staff member shortened it. */
    public record Success(Punishment punishment, @Nullable Punishment supersededOrNull,
            @Nullable Shortened shortenedOrNull) implements PunishResult.Success {

        public Success {
            Preconditions.checkNotNull(punishment, "punishment");
        }

        public Success(final Punishment punishment,
                final @Nullable Punishment supersededOrNull) {
            this(punishment, supersededOrNull, null);
        }

        @Override
        public Optional<Punishment> superseded() {
            return Optional.ofNullable(this.supersededOrNull);
        }
    }

    public record Failure(Reason reason, @Nullable Punishment conflictingOrNull,
            @Nullable Duration retryAfterOrNull) implements PunishResult.Failure {

        public Failure {
            Preconditions.checkNotNull(reason, "reason");
            Preconditions.checkArgument(
                    (reason == Reason.ALREADY_PUNISHED) == (conflictingOrNull != null),
                    "only ALREADY_PUNISHED has a conflicting punishment");
        }

        public Failure(final Reason reason) {
            this(reason, null, null);
        }

        public Failure(final Reason reason, final @Nullable Punishment conflictingOrNull) {
            this(reason, conflictingOrNull, null);
        }

        @Override
        public Optional<Punishment> conflicting() {
            return Optional.ofNullable(this.conflictingOrNull);
        }

        @Override
        public Optional<Duration> retryAfter() {
            return Optional.ofNullable(this.retryAfterOrNull);
        }
    }

}
