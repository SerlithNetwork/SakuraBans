package net.serlith.sakurabans.api.model;

/**
 * Who is told about a punishment.
 */
public enum Visibility {

    /** Broadcast to staff with the notify permission, and to players if configured. */
    NORMAL,

    /** Only staff with the silent notify permission are told. */
    SILENT,

    /** Only the console is told, and it is left out of public lists. The victim is told. */
    HIDDEN,

    /**
     * Nobody is told: no staff notification, no console line and no webhook, and the victim of
     * a mute or warning gets no notice either (a quiet warning is never shown to them, not even
     * when they next join). The punishment is stored, enforced, listed in histories and audited
     * like any other: a muted player is still refused when they chat, and the screen of a ban
     * or kick is still shown. A quiet revocation doesn't tell the victim either. Attempts
     * against a quiet punishment aren't announced: a join refused by a quiet ban, or chat or a
     * blocked command refused by a quiet mute, sends no staff notice and no console line, on
     * any server (silent and hidden punishments still announce them).
     */
    QUIET
}
