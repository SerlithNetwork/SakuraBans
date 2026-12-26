package net.serlith.sakurabans.core.storage.repository;

import net.serlith.sakurabans.core.util.InetAddresses;

import java.net.InetAddress;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface AltPolicy {

    AltPolicy NONE = new AltPolicy() {
        @Override
        public Set<UUID> allowedAccounts() {
            return Set.of();
        }

        @Override
        public Set<InetAddress> allowedAddresses() {
            return Set.of();
        }

        @Override
        public Optional<Duration> recordExpiration() {
            return Optional.empty();
        }
    };

    Set<UUID> allowedAccounts();

    /** Normalized ({@code InetAddresses.normalize}). */
    Set<InetAddress> allowedAddresses();

    default boolean addressAllowed(final InetAddress address) {
        return this.allowedAddresses().contains(InetAddresses.normalize(address));
    }

    Optional<Duration> recordExpiration();

    default Optional<Duration> ipBanDecay() {
        return Optional.empty();
    }

}
