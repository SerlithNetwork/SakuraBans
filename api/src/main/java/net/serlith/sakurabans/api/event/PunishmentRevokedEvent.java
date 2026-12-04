package net.serlith.sakurabans.api.event;

import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.Visibility;

/**
 * After a punishment was revoked.
 *
 * <p>Runs on a SakuraBans worker thread.
 */
public interface PunishmentRevokedEvent extends SakuraEvent {

    /**
     * The punishment, now ended.
     *
     * @return the punishment, with its {@code end()} set to {@code REVOKED}
     */
    Punishment punishment();

    /**
     * Who was told about the revocation: what the command or API call asked for, else the
     * network's default. It is the revocation's own and says nothing of how the punishment was
     * announced; a handler that announces revocations elsewhere reads it here to respect a
     * silent, hidden or quiet one.
     *
     * @return the visibility the revocation was announced with
     */
    Visibility visibility();
}
