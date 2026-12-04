package net.serlith.sakurabans.core.storage.dbo.records;

import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import org.jooq.impl.UpdatableRecordImpl;

import java.io.Serial;
import java.time.Instant;
import java.util.UUID;

public final class SbOnlinePlayersRecord extends UpdatableRecordImpl<SbOnlinePlayersRecord> {

    @Serial
    private static final long serialVersionUID = 1L;

    public SbOnlinePlayersRecord() {
        super(SakuraTables.ONLINE_PLAYERS);
    }

    public UUID uuid() {
        return this.get(SakuraTables.ONLINE_PLAYERS.UUID);
    }

    public String instanceId() {
        return this.get(SakuraTables.ONLINE_PLAYERS.INSTANCE_ID);
    }

    public Instant since() {
        return this.get(SakuraTables.ONLINE_PLAYERS.SINCE);
    }
}
