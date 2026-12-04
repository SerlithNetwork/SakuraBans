package net.serlith.sakurabans.core.model;

import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.template.LadderTemplate;
import net.serlith.sakurabans.api.template.PresetTemplate;
import net.serlith.sakurabans.api.template.TemplateInfo;
import net.serlith.sakurabans.api.template.TemplateType;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Optional;

/** What a template is: a preset of one type, or a ladder. */
public enum TemplateKind {
    BAN(TemplateType.BAN),
    IPBAN(TemplateType.IP_BAN),
    MUTE(TemplateType.MUTE),
    IPMUTE(TemplateType.IP_MUTE),
    WARN(TemplateType.WARN),
    KICK(TemplateType.KICK),
    LADDER(null);

    private static final String LADDER_KEY = "ladder";

    private final @Nullable TemplateType type;

    TemplateKind(final @Nullable TemplateType type) {
        this.type = type;
    }

    /** The preset's type; empty for a ladder. */
    public Optional<TemplateType> type() {
        return Optional.ofNullable(this.type);
    }

    public boolean ladder() {
        return this == LADDER;
    }

    /** As {@code templates.yml} writes it. */
    public String key() {
        return this.type == null ? LADDER_KEY : this.type.key();
    }

    /** The preset of a punishment type that punishes an account. */
    public static TemplateKind of(final PunishmentType type) {
        return of(TemplateType.of(type));
    }

    public static TemplateKind of(final TemplateType type) {
        return switch (type) {
            case BAN -> BAN;
            case IP_BAN -> IPBAN;
            case MUTE -> MUTE;
            case IP_MUTE -> IPMUTE;
            case WARN -> WARN;
            case KICK -> KICK;
        };
    }

    public static TemplateKind of(final TemplateInfo template) {
        return switch (template) {
            case PresetTemplate preset -> of(preset.type());
            case LadderTemplate ladder -> LADDER;
        };
    }

    public static Optional<TemplateKind> parse(final String text) {
        return Arrays.stream(values())
                .filter(kind -> kind.key().equalsIgnoreCase(text.strip()))
                .findFirst();
    }
}
