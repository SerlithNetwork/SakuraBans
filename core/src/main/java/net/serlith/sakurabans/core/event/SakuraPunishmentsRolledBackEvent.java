package net.serlith.sakurabans.core.event;

import net.serlith.sakurabans.api.event.PunishmentsRolledBackEvent;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.punish.RollbackRequest;

import java.util.List;

public record SakuraPunishmentsRolledBackEvent(RollbackRequest request,
        List<Punishment> punishments) implements PunishmentsRolledBackEvent {

    public SakuraPunishmentsRolledBackEvent {
        punishments = List.copyOf(punishments);
    }
}
