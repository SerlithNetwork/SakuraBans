package net.serlith.sakurabans.core.command;

import net.serlith.sakurabans.core.message.MessageService;
import org.incendo.cloud.caption.Caption;
import org.incendo.cloud.caption.CaptionProvider;

public final class SakuraCaptions {

    public static final Caption TARGET = Caption.of("sakurabans.target");
    public static final Caption TARGET_DASH = Caption.of("sakurabans.target-dash");
    public static final Caption DURATION = Caption.of("sakurabans.duration");
    public static final Caption SCOPE = Caption.of("sakurabans.scope");
    public static final Caption QUOTE = Caption.of("sakurabans.quote");

    static final String PREFIX = "command.caption.";

    private SakuraCaptions() {
    }

    public static String messageKey(final Caption caption) {
        return PREFIX + caption.key().replace('_', '-');
    }

    public static CaptionProvider<CommandActor> provider(final MessageService messages) {
        return (caption, actor) -> messages.find(messageKey(caption),
                actor.locale().orElseGet(messages::defaultLocale)).orElse(null);
    }
}
