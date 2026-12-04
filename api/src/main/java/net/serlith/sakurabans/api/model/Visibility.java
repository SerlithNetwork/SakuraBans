package net.serlith.sakurabans.api.model;

/**
 * Who is told about one punishment, revocation or rollback when it is made: its broadcast, its
 * staff notice, the notice to its victim and its webhook. It is an option of that call only
 * and isn't kept with the punishment, so nothing that happens later follows it: a refused join
 * or chat message is announced to staff as for any other punishment, lists, histories and
 * later webhooks (an edit, a void) show it like any other, and revoking it has a visibility of
 * its own.
 */
public enum Visibility {

    /** Broadcast to staff with the notify permission, and to players if configured. */
    NORMAL,

    /** Only staff with the silent notify permission are told. */
    SILENT,

    /** Only the console is told, and no webhook is posted. The victim is told. */
    HIDDEN,

    /**
     * Nobody is told: no staff notification, no console line and no webhook, and the victim of
     * a mute or warning gets no notice either (a quiet warning is never shown to them, not even
     * when they next join). The punishment is stored, enforced, listed in histories and audited
     * like any other: a muted player is still refused when they chat, and the screen of a ban
     * or kick is still shown. A quiet revocation doesn't tell the victim either.
     */
    QUIET
}
