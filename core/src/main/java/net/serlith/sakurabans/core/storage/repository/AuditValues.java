package net.serlith.sakurabans.core.storage.repository;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.core.model.AuditAddresses;
import net.serlith.sakurabans.core.storage.AddressHasher;
import net.serlith.sakurabans.core.util.Scopes;
import org.jspecify.annotations.Nullable;

import java.time.Instant;

/** Audit values; a single address is written as a token ({@link AuditAddresses}). */
public final class AuditValues {

    private AuditValues() {
    }

    /**
     * A victim as an audit value: a range keeps its network as text (staff input, not a
     * player's address); an address is a token.
     */
    public static String victim(final AddressHasher hasher, final Victim victim) {
        return switch (victim) {
            case PlayerVictim player -> player.uuid().toString();
            case AddressVictim address -> address(hasher.hash(address.address()));
            case CompositeVictim composite -> composite.uuid() + "@"
                    + address(hasher.hash(composite.address()));
            case AddressRangeVictim range -> range.network().getHostAddress() + "/"
                    + range.prefixLength();
            case ErasedAddressVictim erased -> erased.uuid().map(uuid -> uuid + "@").orElse("")
                    + AuditAddresses.token(erased.hash());
        };
    }

    public static String address(final byte[] hash) {
        return AuditAddresses.token(AddressRepository.hex(hash));
    }

    public static String expiry(final @Nullable Instant expiry) {
        return expiry == null ? "permanent" : expiry.toString();
    }

    public static String summary(final AddressHasher hasher, final Punishment punishment) {
        return punishment.type() + (punishment.shadow() ? " shadow" : "")
                + " " + victim(hasher, punishment.victim()) + " "
                + Scopes.format(punishment.scope()) + " "
                + expiry(punishment.expiresAt().orElse(null)) + " " + punishment.reason();
    }

}
