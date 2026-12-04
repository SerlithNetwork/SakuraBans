package net.serlith.sakurabans.core.model;

import com.google.common.base.Preconditions;
import net.serlith.sakurabans.api.allow.AllowedAddress;
import net.serlith.sakurabans.api.model.Actor;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.time.Instant;
import java.util.Optional;

public record SakuraAllowedAddress(String hash, @Nullable InetAddress addressOrNull,
        Actor addedBy, Instant addedAt, @Nullable String noteOrNull) implements AllowedAddress {

    public SakuraAllowedAddress {
        hash = ModelChecks.hash(hash, "hash");
        if (addressOrNull != null) {
            addressOrNull = ModelChecks.address(addressOrNull, "address");
        }
        Preconditions.checkNotNull(addedBy, "addedBy");
        Preconditions.checkNotNull(addedAt, "addedAt");
    }

    @Override
    public Optional<InetAddress> address() {
        return Optional.ofNullable(this.addressOrNull);
    }

    @Override
    public Optional<String> note() {
        return Optional.ofNullable(this.noteOrNull);
    }
}
