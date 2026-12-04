package net.serlith.sakurabans.core.storage.repository;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.core.storage.AddressHasher;
import net.serlith.sakurabans.core.storage.dbo.VictimKind;
import net.serlith.sakurabans.core.storage.dbo.tables.SbVictims;
import net.serlith.sakurabans.core.util.InetAddresses;
import net.serlith.sakurabans.core.util.Uuids;
import org.jooq.Condition;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.util.HexFormat;
import java.util.UUID;

/**
 * A victim as {@code sb_victims} stores it. {@code address}: the address of an address or
 * composite victim, which lives in {@code sb_addresses} (null for an erased one, and for players
 * and ranges); {@code network}: a range's, kept in the row.
 */
record StoredVictim(VictimKind kind, UUID uuid, byte @Nullable [] network, short prefixLength,
        byte[] addressHash, @Nullable InetAddress address) {

    private static final byte[] NO_HASH = new byte[AddressHasher.LENGTH];

    static StoredVictim of(final Victim victim, final AddressHasher hasher) {
        return switch (victim) {
            case PlayerVictim player -> new StoredVictim(VictimKind.PLAYER, player.uuid(), null,
                    (short) 0, NO_HASH, null);
            case AddressVictim address -> exact(VictimKind.ADDRESS, Uuids.ZERO, address.address(),
                    hasher);
            case CompositeVictim composite -> exact(VictimKind.COMPOSITE, composite.uuid(),
                    composite.address(), hasher);
            case AddressRangeVictim range -> new StoredVictim(VictimKind.ADDRESS_RANGE,
                    Uuids.ZERO, InetAddresses.toBytes(range.network()),
                    (short) range.prefixLength(), hasher.hash(range.network()), null);
            case ErasedAddressVictim erased -> new StoredVictim(
                    erased.uuid().isPresent() ? VictimKind.COMPOSITE : VictimKind.ADDRESS,
                    erased.uuid().orElse(Uuids.ZERO), null, (short) 0,
                    HexFormat.of().parseHex(erased.hash()), null);
        };
    }

    /** {@code address}: the row's address from {@code sb_addresses}, null if redacted. */
    static Victim victim(final VictimKind kind, final UUID uuid, final byte @Nullable [] network,
            final short prefixLength, final byte[] addressHash,
            final @Nullable InetAddress address) {
        return switch (kind) {
            case PLAYER -> PlayerVictim.of(uuid);
            case ADDRESS_RANGE -> AddressRangeVictim.of(InetAddresses.fromBytes(network),
                    prefixLength);
            case ADDRESS -> address == null
                    ? ErasedAddressVictim.of(HexFormat.of().formatHex(addressHash), null)
                    : AddressVictim.of(address);
            case COMPOSITE -> address == null
                    ? ErasedAddressVictim.of(HexFormat.of().formatHex(addressHash), uuid)
                    : CompositeVictim.of(uuid, address);
        };
    }

    Condition matches(final SbVictims victims) {
        return victims.KIND.eq(this.kind)
                .and(victims.UUID.eq(this.uuid))
                .and(victims.ADDRESS_HASH.eq(this.addressHash))
                .and(this.kind == VictimKind.ADDRESS_RANGE
                        ? victims.PREFIX_LENGTH.eq(this.prefixLength)
                        : DSL.noCondition());
    }

    private static StoredVictim exact(final VictimKind kind, final UUID uuid,
            final InetAddress address, final AddressHasher hasher) {
        return new StoredVictim(kind, uuid, null, (short) 0, hasher.hash(address),
                InetAddresses.normalize(address));
    }
}
