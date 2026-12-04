package net.serlith.sakurabans.api.model;

import java.time.Instant;
import java.util.Optional;

/**
 * An address an account has joined from. {@link #address()} is empty when the address was
 * redacted; the record and its {@link #hash()} stay. Implemented by SakuraBans; don't implement
 * it.
 */
public interface AddressRecord extends KnownAddress {

    /**
     * When the account first joined from this address.
     *
     * @return the first sighting
     */
    Instant firstSeen();

    /**
     * When the account last joined from this address.
     *
     * @return the last sighting, not before {@link #firstSeen()}
     */
    Instant lastSeen();

    /**
     * The server of the last join from this address.
     *
     * @return the server name, or empty if unknown
     */
    Optional<String> lastServer();
}
