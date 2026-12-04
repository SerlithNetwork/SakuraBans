package net.serlith.sakurabans.core.event;

import net.serlith.sakurabans.api.event.PunishmentCreatedEvent;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.Visibility;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

/** {@code activeWarnings}: see {@code InsertOutcome.Inserted}; not part of the API's event. */
public record SakuraPunishmentCreatedEvent(Punishment punishment,
        @Nullable Punishment supersededOrNull, Visibility visibility,
        @Nullable Long activeWarnings)
        implements PunishmentCreatedEvent {

    @Override
    public Optional<Punishment> superseded() {
        return Optional.ofNullable(this.supersededOrNull);
    }

}
