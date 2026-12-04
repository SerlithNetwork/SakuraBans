package net.serlith.sakurabans.api.model;

import java.net.InetAddress;
import java.util.Optional;

/**
 * A single address SakuraBans has stored. Every address is kept once, under a keyed hash; a data
 * erase ({@link net.serlith.sakurabans.api.data.PlayerDataService#erase}) can redact the address
 * itself while the hash stays, so the address may be absent. It comes back when the address is
 * seen again (a join from it, or a punishment or allow-list entry naming it). Implemented by
 * SakuraBans; don't implement it.
 */
public interface KnownAddress {

    /**
     * The address.
     *
     * @return the address, without host name or IPv6 scope id, or empty if it was redacted
     */
    Optional<InetAddress> address();

    /**
     * The keyed hash of the address, the same value {@link ErasedAddressVictim#hash()} shows.
     * Two records with the same hash name the same address, redacted or not.
     *
     * @return {@link ErasedAddressVictim#HASH_LENGTH} lower-case hexadecimal digits
     */
    String hash();

    /**
     * Whether the address was redacted.
     *
     * @return {@code true} if {@link #address()} is empty
     */
    default boolean redacted() {
        return this.address().isEmpty();
    }
}
