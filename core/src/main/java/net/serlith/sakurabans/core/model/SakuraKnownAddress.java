package net.serlith.sakurabans.core.model;

import net.serlith.sakurabans.api.model.KnownAddress;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.util.Optional;

public record SakuraKnownAddress(String hash, @Nullable InetAddress addressOrNull)
        implements KnownAddress {

    public SakuraKnownAddress {
        hash = ModelChecks.hash(hash, "hash");
        if (addressOrNull != null) {
            addressOrNull = ModelChecks.address(addressOrNull, "address");
        }
    }

    @Override
    public Optional<InetAddress> address() {
        return Optional.ofNullable(this.addressOrNull);
    }
}
