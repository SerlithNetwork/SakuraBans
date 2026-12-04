package net.serlith.sakurabans.core.storage.dbo.tables;

import net.serlith.sakurabans.core.storage.dbo.Indexes;
import net.serlith.sakurabans.core.storage.dbo.Keys;
import net.serlith.sakurabans.core.storage.dbo.SbTable;
import net.serlith.sakurabans.core.storage.dbo.SbTypes;
import net.serlith.sakurabans.core.storage.dbo.records.SbOnlinePlayersRecord;
import org.jooq.Index;
import org.jooq.Name;
import org.jooq.Table;
import org.jooq.TableField;
import org.jooq.UniqueKey;
import org.jooq.impl.DSL;
import org.jooq.impl.SQLDataType;
import org.jspecify.annotations.Nullable;

import java.io.Serial;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Who is online on which server ({@code sb_instances.id}). A row is only as good as its
 * server's heartbeat: a server that stopped without deleting its rows leaves them behind.
 */
public final class SbOnlinePlayers extends SbTable<SbOnlinePlayersRecord> {

    @Serial
    private static final long serialVersionUID = 1L;

    public final TableField<SbOnlinePlayersRecord, UUID> UUID = createField(
            DSL.name("uuid"), SbTypes.UUID.nullable(false), this, "");

    public final TableField<SbOnlinePlayersRecord, String> INSTANCE_ID = createField(
            DSL.name("instance_id"), SQLDataType.VARCHAR(36).nullable(false), this, "");

    public final TableField<SbOnlinePlayersRecord, Instant> SINCE = createField(
            DSL.name("since"), SbTypes.INSTANT.nullable(false), this, "");

    public SbOnlinePlayers(final String prefix) {
        this(prefix, DSL.name(prefix + "online_players"), null);
    }

    private SbOnlinePlayers(final String prefix, final Name alias,
            final @Nullable Table<SbOnlinePlayersRecord> aliased) {
        super(prefix, alias, aliased);
    }

    @Override
    public Class<SbOnlinePlayersRecord> getRecordType() {
        return SbOnlinePlayersRecord.class;
    }

    @Override
    public UniqueKey<SbOnlinePlayersRecord> getPrimaryKey() {
        return Keys.ONLINE_PLAYERS_PK;
    }

    @Override
    public List<Index> getIndexes() {
        return List.of(
                Indexes.ONLINE_PLAYERS_INSTANCE_IX);
    }

    @Override
    public SbOnlinePlayers as(final String alias) {
        return new SbOnlinePlayers(this.prefix(), DSL.name(alias), this);
    }

    @Override
    public SbOnlinePlayers as(final Name alias) {
        return new SbOnlinePlayers(this.prefix(), alias, this);
    }

    @Override
    public SbOnlinePlayers rename(final String name) {
        return new SbOnlinePlayers(this.prefix(), DSL.name(name), null);
    }

    @Override
    public SbOnlinePlayers rename(final Name name) {
        return new SbOnlinePlayers(this.prefix(), name, null);
    }
}
