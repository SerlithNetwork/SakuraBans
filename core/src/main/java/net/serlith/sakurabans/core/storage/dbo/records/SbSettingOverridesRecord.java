package net.serlith.sakurabans.core.storage.dbo.records;

import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import org.jooq.impl.UpdatableRecordImpl;

import java.io.Serial;
import java.time.Instant;

public final class SbSettingOverridesRecord extends UpdatableRecordImpl<SbSettingOverridesRecord> {

    @Serial
    private static final long serialVersionUID = 1L;

    public SbSettingOverridesRecord() {
        super(SakuraTables.SETTING_OVERRIDES);
    }

    public Integer scopeId() {
        return this.get(SakuraTables.SETTING_OVERRIDES.SCOPE_ID);
    }

    public String name() {
        return this.get(SakuraTables.SETTING_OVERRIDES.K);
    }

    public SbSettingOverridesRecord name(final String value) {
        this.set(SakuraTables.SETTING_OVERRIDES.K, value);
        return this;
    }

    public String value() {
        return this.get(SakuraTables.SETTING_OVERRIDES.V);
    }

    public SbSettingOverridesRecord value(final String value) {
        this.set(SakuraTables.SETTING_OVERRIDES.V, value);
        return this;
    }

    public Instant updatedAt() {
        return this.get(SakuraTables.SETTING_OVERRIDES.UPDATED_AT);
    }

    public SbSettingOverridesRecord updatedAt(final Instant value) {
        this.set(SakuraTables.SETTING_OVERRIDES.UPDATED_AT, value);
        return this;
    }
}
