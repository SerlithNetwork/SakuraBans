package net.serlith.sakurabans.api.template;

/**
 * A preset: the reason, duration, message and options of one {@link TemplateType}, used with
 * {@code -t} on that type's commands or as {@code DraftPunishment.template(name)}. A preset has
 * no ladder. Implemented by SakuraBans; don't implement it.
 */
public non-sealed interface PresetTemplate extends TemplateInfo {

    /**
     * What it results in: an IP ban preset is not a ban preset. A draft of its
     * {@link TemplateType#punishment() punishment type} may name it; whether the victim fits is
     * decided by {@link TemplateType#address()}.
     *
     * @return the type
     */
    TemplateType type();

    /**
     * How long its punishments last. Always open for a kick.
     *
     * @return the duration
     */
    TemplateDuration duration();
}
