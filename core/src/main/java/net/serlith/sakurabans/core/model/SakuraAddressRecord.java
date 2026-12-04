package net.serlith.sakurabans.core.model;

import net.serlith.sakurabans.api.model.AddressRecord;
import net.serlith.sakurabans.api.model.Lengths;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.time.Instant;
import java.util.Optional;

public record SakuraAddressRecord(
        String hash, @Nullable InetAddress addressOrNull, Instant firstSeen, Instant lastSeen,
        @Nullable String lastServerOrNull) implements AddressRecord {

    public SakuraAddressRecord {
        hash = ModelChecks.hash(hash, "hash");
        if (addressOrNull != null) {
            addressOrNull = ModelChecks.address(addressOrNull, "address");
        }
        ModelChecks.seen(firstSeen, lastSeen);
        ModelChecks.optionalText(lastServerOrNull, Lengths.MAX_IDENTIFIER, "lastServer");
    }

    @Override
    public Optional<InetAddress> address() {
        return Optional.ofNullable(this.addressOrNull);
    }

    @Override
    public Optional<String> lastServer() {
        return Optional.ofNullable(this.lastServerOrNull);
    }
}
