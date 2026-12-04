package net.serlith.sakurabans.core.model;

import com.google.common.base.Preconditions;
import net.serlith.sakurabans.api.model.Lengths;
import net.serlith.sakurabans.api.model.PlayerProfileView;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** {@code knownNameOrNull}: null for an account whose name was erased; it is named by its UUID. */
public record SakuraPlayerProfileView(UUID uuid, @Nullable String knownNameOrNull,
        Instant firstSeen, Instant lastSeen, @Nullable InetAddress lastAddressOrNull)
        implements PlayerProfileView {

    public SakuraPlayerProfileView {
        Preconditions.checkNotNull(uuid, "uuid");
        if (knownNameOrNull != null) {
            ModelChecks.name(knownNameOrNull, Lengths.MAX_PLAYER_NAME, "name");
        }
        ModelChecks.seen(firstSeen, lastSeen);
        if (lastAddressOrNull != null) {
            lastAddressOrNull = ModelChecks.address(lastAddressOrNull, "lastAddress");
        }
    }

    @Override
    public String name() {
        return this.knownNameOrNull == null ? this.uuid.toString() : this.knownNameOrNull;
    }

    /** The profile's name unless it only stands for an erased one: never cache or suggest that. */
    public static Optional<String> knownName(final PlayerProfileView profile) {
        final String name = profile.name();
        return name.equals(profile.uuid().toString()) ? Optional.empty() : Optional.of(name);
    }

    @Override
    public Optional<InetAddress> lastAddress() {
        return Optional.ofNullable(this.lastAddressOrNull);
    }
}
