package net.serlith.sakurabans.api.template;

import net.serlith.sakurabans.api.model.PunishmentType;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

/**
 * What a {@link PresetTemplate} or a {@link TemplateStep} results in. A ban and an IP ban (and a
 * mute and an IP mute) are different types: the first punishes an account, the second an
 * address, so a template's message always belongs to one kind of screen or notice. Both create
 * a punishment of the same {@link PunishmentType}.
 */
public enum TemplateType {

    /** A ban of an account. */
    BAN("ban", PunishmentType.BAN, false),

    /** A ban of an address: {@code type: ipban}, as {@code /ipban} issues. */
    IP_BAN("ipban", PunishmentType.BAN, true),

    /** A mute of an account. */
    MUTE("mute", PunishmentType.MUTE, false),

    /** A mute of an address: {@code type: ipmute}, as {@code /ipmute} issues. */
    IP_MUTE("ipmute", PunishmentType.MUTE, true),

    /** A warning. */
    WARN("warn", PunishmentType.WARN, false),

    /** A kick. */
    KICK("kick", PunishmentType.KICK, false);

    private final String key;
    private final PunishmentType punishment;
    private final boolean address;

    TemplateType(final String key, final PunishmentType punishment, final boolean address) {
        this.key = key;
        this.punishment = punishment;
        this.address = address;
    }

    /**
     * The type as {@code templates.yml} writes it.
     *
     * @return {@code ban}, {@code ipban}, {@code mute}, {@code ipmute}, {@code warn} or
     *         {@code kick}
     */
    public String key() {
        return this.key;
    }

    /**
     * The type of the punishments it creates.
     *
     * @return the punishment type
     */
    public PunishmentType punishment() {
        return this.punishment;
    }

    /**
     * Whether it punishes an address. Applied to a player, such a type punishes the account
     * together with its current (else its last known) address, as {@code /ipban} does; an
     * address or a range is punished as it is. A type that doesn't punish an address refuses a
     * victim with one when it is a ban or a mute ({@code TEMPLATE_VICTIM_MISMATCH}).
     *
     * @return {@code true} for {@link #IP_BAN} and {@link #IP_MUTE}
     */
    public boolean address() {
        return this.address;
    }

    /**
     * The type that punishes an account with a punishment type.
     *
     * @param punishment the punishment type
     * @return {@link #BAN}, {@link #MUTE}, {@link #WARN} or {@link #KICK}
     */
    public static TemplateType of(final PunishmentType punishment) {
        return switch (Objects.requireNonNull(punishment, "punishment")) {
            case BAN -> BAN;
            case MUTE -> MUTE;
            case WARN -> WARN;
            case KICK -> KICK;
        };
    }

    /**
     * Reads a type from its {@link #key()}.
     *
     * @param key the key, in any case
     * @return the type, or empty if there is none of that key
     */
    public static Optional<TemplateType> parse(final String key) {
        final String stripped = Objects.requireNonNull(key, "key").strip();
        return Arrays.stream(values())
                .filter(type -> type.key.equalsIgnoreCase(stripped))
                .findFirst();
    }
}
