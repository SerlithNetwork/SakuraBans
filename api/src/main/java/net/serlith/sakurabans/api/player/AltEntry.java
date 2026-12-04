package net.serlith.sakurabans.api.player;

import net.serlith.sakurabans.api.model.AddressStrictness;
import net.serlith.sakurabans.api.model.KnownAddress;
import net.serlith.sakurabans.api.model.PlayerProfileView;
import net.serlith.sakurabans.api.model.PunishmentType;

import java.util.List;
import java.util.Set;

/**
 * An account linked to another one through shared addresses. Implemented by SakuraBans; don't
 * implement it.
 */
public interface AltEntry {

    /**
     * The linked account.
     *
     * @return the account
     */
    PlayerProfileView account();

    /**
     * The addresses that link the two accounts (for {@link AddressStrictness#STERN}, the
     * addresses of the intermediate account). Accounts are linked by the addresses' hashes, so a
     * redacted address still links them; it has no {@link KnownAddress#address()}.
     *
     * @return the addresses
     */
    List<KnownAddress> sharedAddresses();

    /**
     * The types of punishment the linked account has active, in any scope.
     *
     * @return the types, empty if it has none
     */
    Set<PunishmentType> activePunishments();
}
