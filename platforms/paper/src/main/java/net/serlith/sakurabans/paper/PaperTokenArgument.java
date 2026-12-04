package net.serlith.sakurabans.paper;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.leangen.geantyref.TypeToken;
import io.papermc.paper.command.brigadier.argument.CustomArgumentType;
import net.serlith.sakurabans.core.command.CommandActor;
import net.serlith.sakurabans.core.command.parser.QuotedTokens;
import net.serlith.sakurabans.core.command.parser.TokenParsers;
import org.incendo.cloud.brigadier.CloudBrigadierManager;
import org.incendo.cloud.parser.ArgumentParser;

/**
 * One token up to the next space, whatever its characters, or a value in double quotes; Cloud
 * parses it afterwards.
 */
@SuppressWarnings("UnstableApiUsage")
final class PaperTokenArgument implements CustomArgumentType<String, String> {

    /*
     * Only decides what the client shows while typing (highlighting, where the argument ends):
     * a value with other characters than 0-9 A-Z a-z _ - . + is typed in double quotes there.
     * The server accepts any token, quoted or not (QuotedTokens). The same type as on Velocity.
     */
    static final ArgumentType<String> CLIENT_TYPE = StringArgumentType.string();

    static final PaperTokenArgument INSTANCE = new PaperTokenArgument();

    private PaperTokenArgument() {
    }

    /** Must run before the commands are installed. */
    static <S> void register(final CloudBrigadierManager<CommandActor, S> brigadier) {
        for (final Class<? extends ArgumentParser<CommandActor, ?>> type : TokenParsers.CLASSES) {
            register(brigadier, type);
        }
    }

    private static <S, K extends ArgumentParser<CommandActor, ?>> void register(
            final CloudBrigadierManager<CommandActor, S> brigadier, final Class<K> type) {
        brigadier.registerMapping(TypeToken.get(type),
                builder -> builder.cloudSuggestions().toConstant(INSTANCE));
    }

    @Override
    public String parse(final StringReader reader) {
        final int start = reader.getCursor();
        reader.setCursor(QuotedTokens.end(reader.getString(), start));
        return reader.getString().substring(start, reader.getCursor());
    }

    @Override
    public ArgumentType<String> getNativeType() {
        return CLIENT_TYPE;
    }
}
