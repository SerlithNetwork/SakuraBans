package net.serlith.sakurabans.core.storage.repository;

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
        public Set<String> allowedAddressHashes() {
            return Set.of();
        }

        @Override
        public boolean addressAllowed(final InetAddress address) {
            return false;
        }

        @Override
        public Optional<Duration> recordExpiration() {
            return Optional.empty();
        }
    };

    Set<UUID> allowedAccounts();

    /** The keyed hashes (lower-case hex) of the allow-listed addresses, redacted ones too. */
    Set<String> allowedAddressHashes();

    boolean addressAllowed(InetAddress address);

    Optional<Duration> recordExpiration();

    default Optional<Duration> ipBanDecay() {
        return Optional.empty();
    }

}
