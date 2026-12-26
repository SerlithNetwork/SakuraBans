package net.serlith.sakurabans.core.model;

public enum SubjectType {
    PUNISHMENT,
    TEMPLATE,
    SETTINGS,
    MESSAGE,
    PLAYER,
    ALLOW_LIST,
    IMPORT,
    /** An address or a range without a player (a ladder applied to it, its reset). */
    ADDRESS
}
