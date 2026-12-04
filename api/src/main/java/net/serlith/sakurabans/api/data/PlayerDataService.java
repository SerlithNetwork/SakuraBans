package net.serlith.sakurabans.api.data;

import net.serlith.sakurabans.api.model.Actor;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Data subject requests. Both operations are audited. Every method returns a future completed on
 * a worker thread. Implemented by SakuraBans; don't implement it.
 */
public interface PlayerDataService {

    /**
     * Collects everything SakuraBans stores about an account.
     *
     * @param uuid the account
     * @param actor who requests the export
     * @return the export, or {@code Forbidden}
     */
    CompletableFuture<PlayerDataResult<PlayerDataExport>> export(UUID uuid, Actor actor);

    /**
     * Erases an account's personal data, keeping every punishment in force and every UUID. It
     * is not a way to escape a punishment or alt detection: the account stays linked to its
     * addresses by their keyed hashes.
     *
     * <p>Kept: every punishment naming the account, ended or active, and every UUID (victims,
     * operators, revokers, voiders, audit actors and subjects, the allow-list); the account's
     * address history as hashes (alt detection keeps working), its last address hash, the
     * address it had when punished, address and composite victims and allow-list entries. Audit
     * entries are kept; they never hold an address as text, only a reference to its hash.
     *
     * <p>Removed or redacted:
     * <ul>
     *   <li>the profile's name (it reads {@code erased} until the account joins again) and the
     *       name history;</li>
     *   <li>name snapshots of the account as staff (operator, revoker, voider, evidence and
     *       allow-list adder, lockdown starter, audit actor) become the text {@code erased};</li>
     *   <li>evidence of punishments naming the account;</li>
     *   <li>the plain text of every address of the account (its history, its last address, its
     *       composite victims, the addresses it had when punished), also where another account
     *       shares the address; only the keyed hash stays (see
     *       {@link EraseResult#addressesRedacted()}). Punishments on such an address then name
     *       an {@link net.serlith.sakurabans.api.model.ErasedAddressVictim} and still apply to
     *       connections from that exact address. Range victims are untouched.</li>
     * </ul>
     *
     * <p>A redaction isn't permanent: when anyone connects from the address again, or a
     * punishment names it again, its plain text is stored again.
     *
     * <p>Not handled: free text (reasons, notes), names inside audit values, export files, server
     * logs and webhooks already sent.
     *
     * @param uuid the account
     * @param actor who requests the erase
     * @return what was removed or changed, or {@code Forbidden}
     */
    CompletableFuture<PlayerDataResult<EraseResult>> erase(UUID uuid, Actor actor);
}
