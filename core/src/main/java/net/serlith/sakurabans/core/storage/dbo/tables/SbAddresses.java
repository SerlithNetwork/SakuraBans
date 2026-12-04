package net.serlith.sakurabans.core.storage.dbo.tables;

import net.serlith.sakurabans.core.storage.dbo.Keys;
import net.serlith.sakurabans.core.storage.dbo.SbTable;
import net.serlith.sakurabans.core.storage.dbo.SbTypes;
import net.serlith.sakurabans.core.storage.dbo.records.SbAddressesRecord;
import org.jooq.*;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;

import java.io.Serial;
import java.net.InetAddress;
import java.time.Instant;
import java.util.List;

/**
 * Every single address SakuraBans knows, once, under its keyed hash; the other tables keep only
 * the hash. A null address is a redacted one: the hash still matches it.
 */
public final class SbAddresses extends SbTable<SbAddressesRecord> {

    @Serial
    private static final long serialVersionUID = 1L;

    public final TableField<SbAddressesRecord, byte[]> HASH = createField(
            DSL.name("hash"), SbTypes.binary(32).nullable(false), this, "");

    public final TableField<SbAddressesRecord, InetAddress> ADDRESS = createField(
            DSL.name("address"), SbTypes.INET.nullable(true), this, "");

    public final TableField<SbAddressesRecord, Instant> FIRST_SEEN = createField(
            DSL.name("first_seen"), SbTypes.INSTANT.nullable(false), this, "");

    public SbAddresses(final String prefix) {
        this(prefix, DSL.name(prefix + "addresses"), null);
    }

    private SbAddresses(final String prefix, final Name alias,
            final @Nullable Table<SbAddressesRecord> aliased) {
        super(prefix, alias, aliased);
    }

    @Override
    public Class<SbAddressesRecord> getRecordType() {
        return SbAddressesRecord.class;
    }

    @Override
    public UniqueKey<SbAddressesRecord> getPrimaryKey() {
        return Keys.ADDRESSES_PK;
    }

    @Override
    public List<Constraint> checks() {
        return List.of(
                this.check("address_ck", octets(this.HASH).eq(32)
                        .and(this.ADDRESS.isNull().or(octets(this.ADDRESS).in(4, 16)))));
    }

    @Override
    public SbAddresses as(final String alias) {
        return new SbAddresses(this.prefix(), DSL.name(alias), this);
    }

    @Override
    public SbAddresses as(final Name alias) {
        return new SbAddresses(this.prefix(), alias, this);
    }

    @Override
    public SbAddresses rename(final String name) {
        return new SbAddresses(this.prefix(), DSL.name(name), null);
    }

    @Override
    public SbAddresses rename(final Name name) {
        return new SbAddresses(this.prefix(), name, null);
    }
}
