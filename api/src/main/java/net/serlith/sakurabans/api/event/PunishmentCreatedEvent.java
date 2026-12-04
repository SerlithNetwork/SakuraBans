package net.serlith.sakurabans.api.event;

import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.Visibility;

import java.util.Optional;

/**
 * After a punishment was stored and enforced.
 *
 * <p>Runs on a SakuraBans worker thread.
 */
public interface PunishmentCreatedEvent extends SakuraEvent {

    /**
     * The new punishment.
     *
     * @return the punishment
     */
    Punishment punishment();

    /**
     * The punishment it replaced under the override policy.
     *
     * @return the superseded punishment, or empty
     */
    Optional<Punishment> superseded();

    /**
     * Who was told about it: what the command or API call asked for, else the default (the
     * template's {@code silent} setting, else the network's). It isn't kept with the
     * punishment; a handler that announces punishments elsewhere (a log, a chat bridge) reads
     * it here to respect a silent, hidden or quiet one.
     *
     * @return the visibility the punishment was announced with
     */
    Visibility visibility();
}
