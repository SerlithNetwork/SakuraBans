package net.serlith.sakurabans.core.storage.repository;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.core.util.InetAddresses;
import net.serlith.sakurabans.core.util.Scopes;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.time.Instant;

public final class AuditValues {

    private AuditValues() {
    }

    public static String victim(final Victim victim) {
        return switch (victim) {
            case PlayerVictim player -> player.uuid().toString();
            case AddressVictim address -> address(address.address());
            case CompositeVictim composite -> composite.uuid() + "@"
                    + address(composite.address());
            case AddressRangeVictim range -> range.network().getHostAddress() + "/"
                    + range.prefixLength();
        };
    }

    public static String address(final InetAddress address) {
        return InetAddresses.normalize(address).getHostAddress();
    }

    public static String expiry(final @Nullable Instant expiry) {
        return expiry == null ? "permanent" : expiry.toString();
    }

    public static String summary(final Punishment punishment) {
        return punishment.type() + (punishment.shadow() ? " shadow" : "")
                + " " + victim(punishment.victim()) + " "
                + Scopes.format(punishment.scope()) + " "
                + expiry(punishment.expiresAt().orElse(null)) + " " + punishment.reason();
    }

}
