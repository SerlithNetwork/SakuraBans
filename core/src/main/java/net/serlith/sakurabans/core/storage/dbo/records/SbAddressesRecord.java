package net.serlith.sakurabans.core.storage.dbo.records;

import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import org.jooq.impl.UpdatableRecordImpl;
import org.jspecify.annotations.Nullable;

import java.io.Serial;
import java.net.InetAddress;
import java.time.Instant;

public final class SbAddressesRecord extends UpdatableRecordImpl<SbAddressesRecord> {

    @Serial
    private static final long serialVersionUID = 1L;

    public SbAddressesRecord() {
        super(SakuraTables.ADDRESSES);
    }

    public byte[] hash() {
        return this.get(SakuraTables.ADDRESSES.HASH);
    }

    public SbAddressesRecord hash(final byte[] value) {
        this.set(SakuraTables.ADDRESSES.HASH, value);
        return this;
    }

    public @Nullable InetAddress address() {
        return this.get(SakuraTables.ADDRESSES.ADDRESS);
    }

    public SbAddressesRecord address(final @Nullable InetAddress value) {
        this.set(SakuraTables.ADDRESSES.ADDRESS, value);
        return this;
    }

    public Instant firstSeen() {
        return this.get(SakuraTables.ADDRESSES.FIRST_SEEN);
    }

    public SbAddressesRecord firstSeen(final Instant value) {
        this.set(SakuraTables.ADDRESSES.FIRST_SEEN, value);
        return this;
    }
}
