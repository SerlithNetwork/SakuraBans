package net.serlith.sakurabans.api.data;

import java.util.UUID;

/**
 * What an erase removed or changed. Punishments, UUIDs and the links between an account and the
 * hashes of its addresses are never removed by an erase; see
 * {@link PlayerDataService#erase(UUID, net.serlith.sakurabans.api.model.Actor)}. Implemented by
 * SakuraBans; don't implement it.
 */
public interface EraseResult {

    /**
     * The account.
     *
     * @return the account's UUID
     */
    UUID uuid();

    /**
     * Names deleted from its name history.
     *
     * @return the count
     */
    long namesRemoved();

    /**
     * Addresses whose plain text was removed: every address the account was seen on, its last
     * address, the addresses of its composite victims and the addresses it had when it was
     * punished. Only their keyed hashes stay, so the account's address history, its alt links,
     * its allow-list entries and every punishment on those addresses are kept and still match.
     * An address another account was also seen on is redacted for that account too. A
     * redaction isn't permanent: when anyone connects from the address again, its plain text is
     * stored again. Addresses already without plain text aren't counted.
     *
     * @return the count
     */
    long addressesRedacted();

    /**
     * Evidence links deleted from punishments naming the account.
     *
     * @return the count
     */
    long evidenceRemoved();

    /**
     * Punishments naming the account (as a player, composite or hashed victim), all kept.
     *
     * @return the count
     */
    long punishmentsKept();

    /**
     * Name snapshots of the account as staff (operator, revoker, voider, evidence and allow-list
     * adder, lockdown starter, audit actor) replaced with the text {@code erased}. Their UUIDs
     * stay.
     *
     * @return the number of rows changed
     */
    long namesRedacted();
}
