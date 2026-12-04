package net.serlith.sakurabans.core.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.incendo.cloud.caption.Caption;
import org.incendo.cloud.caption.CaptionVariable;
import org.incendo.cloud.minecraft.extras.caption.ComponentCaptionFormatter;
import org.incendo.cloud.minecraft.extras.caption.RichVariable;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Cloud's own formatter (cloud-minecraft-extras 2.0.1) registers every variable under its Cloud
 * name, and some of those are not valid MiniMessage tag names ({@code acceptableValues},
 * {@code stringMode}): the tag throws and the command fails. This one registers them in snake
 * case ({@code acceptable_values}) and keeps user input out of the markup.
 */
public final class SakuraCaptionFormatter implements ComponentCaptionFormatter<CommandActor> {

    private static final Pattern CAMEL_CASE = Pattern.compile("([a-z0-9])([A-Z])");

    private final MiniMessage miniMessage;
    private final TagResolver styles;

    public SakuraCaptionFormatter(final MiniMessage miniMessage, final TagResolver styles) {
        this.miniMessage = miniMessage;
        this.styles = styles;
    }

    /** The name a Cloud caption variable has in the texts of {@code lang/en_US.yml}. */
    public static String tagName(final String variable) {
        return CAMEL_CASE.matcher(variable).replaceAll("$1_$2").toLowerCase(Locale.ROOT);
    }

    @Override
    public Component formatCaption(final Caption captionKey, final CommandActor recipient,
            final String caption, final List<CaptionVariable> variables) {
        final TagResolver.Builder resolvers = TagResolver.builder().resolver(this.styles);
        for (final CaptionVariable variable : variables) {
            final String name = tagName(variable.key());
            if (variable instanceof RichVariable rich) {
                resolvers.resolver(Placeholder.component(name, rich.component()));
            } else {
                resolvers.resolver(Placeholder.unparsed(name, variable.value()));
            }
        }
        return this.miniMessage.deserialize(caption, resolvers.build());
    }
}
