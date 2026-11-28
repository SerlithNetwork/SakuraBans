package net.serlith.sakurabans.core.enforce;

import com.google.common.base.Preconditions;
import net.kyori.adventure.text.Component;
import net.serlith.sakurabans.api.event.PlayerDenyEvent.Denial;
import net.serlith.sakurabans.api.model.Punishment;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

public sealed interface LoginDecision {

    record Allowed(@Nullable Component noticeOrNull) implements LoginDecision {

        public Allowed() {
            this(null);
        }

        public Optional<Component> notice() {
            return Optional.ofNullable(this.noticeOrNull);
        }
    }

    record Denied(Component screen, Denial denial, @Nullable Punishment punishment,
            @Nullable String fallbackOrNull) implements LoginDecision {
        public Denied {
            Preconditions.checkNotNull(screen, "screen");
            Preconditions.checkNotNull(denial, "denial");
        }

        public Denied(final Component screen, final Denial denial,
                final @Nullable Punishment punishment) {
            this(screen, denial, punishment, null);
        }

        public Optional<String> fallback() {
            return Optional.ofNullable(this.fallbackOrNull);
        }

    }

}
