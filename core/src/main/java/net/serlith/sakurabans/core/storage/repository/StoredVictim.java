package net.serlith.sakurabans.core.storage.repository;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.core.storage.dbo.VictimKind;
import net.serlith.sakurabans.core.storage.dbo.tables.SbVictims;
import net.serlith.sakurabans.core.util.InetAddresses;
import net.serlith.sakurabans.core.util.Uuids;
import org.jooq.Condition;

import java.util.UUID;

/**
 * A victim as {@code sb_victims} stores it. {@code address}: empty for a player, the address of
 * an address or composite victim, a range's network.
 */
record StoredVictim(VictimKind kind, UUID uuid, byte[] address, short prefixLength) {

    private static final byte[] NO_ADDRESS = new byte[0];

    static StoredVictim of(final Victim victim) {
        return switch (victim) {
            case PlayerVictim player -> new StoredVictim(VictimKind.PLAYER, player.uuid(),
                    NO_ADDRESS, (short) 0);
            case AddressVictim address -> new StoredVictim(VictimKind.ADDRESS, Uuids.ZERO,
                    InetAddresses.toBytes(InetAddresses.normalize(address.address())), (short) 0);
            case CompositeVictim composite -> new StoredVictim(VictimKind.COMPOSITE,
                    composite.uuid(),
                    InetAddresses.toBytes(InetAddresses.normalize(composite.address())),
                    (short) 0);
            case AddressRangeVictim range -> new StoredVictim(VictimKind.ADDRESS_RANGE,
                    Uuids.ZERO, InetAddresses.toBytes(range.network()),
                    (short) range.prefixLength());
        };
    }

    static Victim victim(final VictimKind kind, final UUID uuid, final byte[] address,
            final short prefixLength) {
        return switch (kind) {
            case PLAYER -> PlayerVictim.of(uuid);
            case ADDRESS -> AddressVictim.of(InetAddresses.fromBytes(address));
            case COMPOSITE -> CompositeVictim.of(uuid, InetAddresses.fromBytes(address));
            case ADDRESS_RANGE -> AddressRangeVictim.of(InetAddresses.fromBytes(address),
                    prefixLength);
        };
    }

    Condition matches(final SbVictims victims) {
        return victims.KIND.eq(this.kind)
                .and(victims.UUID.eq(this.uuid))
                .and(victims.ADDRESS.eq(this.address))
                .and(victims.PREFIX_LENGTH.eq(this.prefixLength));
    }
}
