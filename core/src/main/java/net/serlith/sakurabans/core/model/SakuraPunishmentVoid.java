package net.serlith.sakurabans.core.model;

import com.google.common.base.Preconditions;
import net.serlith.sakurabans.api.model.Actor;
import net.serlith.sakurabans.api.model.Lengths;
import net.serlith.sakurabans.api.model.PunishmentVoid;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.Optional;

public record SakuraPunishmentVoid(Instant at, Actor actor, @Nullable String reasonOrNull)
        implements PunishmentVoid {

    public SakuraPunishmentVoid {
        Preconditions.checkNotNull(at, "at");
        Preconditions.checkNotNull(actor, "actor");
        ModelChecks.optionalText(reasonOrNull, Lengths.MAX_REASON, "reason");
    }

    @Override
    public Optional<String> reason() {
        return Optional.ofNullable(this.reasonOrNull);
    }
}
