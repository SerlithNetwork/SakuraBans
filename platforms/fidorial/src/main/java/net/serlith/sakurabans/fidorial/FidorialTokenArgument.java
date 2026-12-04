package net.serlith.sakurabans.fidorial;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import fr.fidorial.command.argument.Arguments;
import io.leangen.geantyref.TypeToken;
import net.serlith.sakurabans.core.command.CommandActor;
import net.serlith.sakurabans.core.command.parser.TokenParsers;
import org.incendo.cloud.brigadier.CloudBrigadierManager;
import org.incendo.cloud.parser.ArgumentParser;

final class FidorialTokenArgument {

    /*
     * Only decides what the client shows while typing (highlighting, where the argument ends):
     * a value with other characters than 0-9 A-Z a-z _ - . + is typed in double quotes there.
     * The server accepts any token, quoted or not. The same type as on Paper and Velocity.
     */
    static final ArgumentType<String> CLIENT_TYPE = StringArgumentType.string();

    private FidorialTokenArgument() {
    }

    /**
     * Must run before the commands are installed. Without quotes {@code string()} stops at the
     * first character it doesn't allow; the mapper reads on to the next space, so the token is
     * whole.
     */
    static <S> void register(final CloudBrigadierManager<CommandActor, S> brigadier,
            final Arguments arguments) {
        final ArgumentType<String> token = arguments.map(CLIENT_TYPE,
                (word, reader) -> word + rest(reader));
        for (final Class<? extends ArgumentParser<CommandActor, ?>> type : TokenParsers.CLASSES) {
            register(brigadier, type, token);
        }
    }

    private static <S, K extends ArgumentParser<CommandActor, ?>> void register(
            final CloudBrigadierManager<CommandActor, S> brigadier, final Class<K> type,
            final ArgumentType<String> token) {
        brigadier.registerMapping(TypeToken.get(type),
                builder -> builder.cloudSuggestions().toConstant(token));
    }

    static String rest(final StringReader reader) {
        final int start = reader.getCursor();
        while (reader.canRead() && reader.peek() != ' ') {
            reader.skip();
        }
        return reader.getString().substring(start, reader.getCursor());
    }
}
