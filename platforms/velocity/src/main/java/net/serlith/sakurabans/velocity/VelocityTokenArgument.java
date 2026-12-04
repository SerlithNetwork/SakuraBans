package net.serlith.sakurabans.velocity;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.leangen.geantyref.TypeToken;
import net.serlith.sakurabans.core.command.CommandActor;
import net.serlith.sakurabans.core.command.parser.TokenParsers;
import org.incendo.cloud.brigadier.CloudBrigadierManager;
import org.incendo.cloud.parser.ArgumentParser;

final class VelocityTokenArgument {

    /*
     * Velocity has no custom argument types, so this built-in type is also what the proxy parses
     * with, for players and its console alike: a value with other characters than
     * 0-9 A-Z a-z _ - . + must be in double quotes. Cloud then parses the raw line and the core
     * removes the quotes (QuotedTokens).
     */
    static final ArgumentType<String> TYPE = StringArgumentType.string();

    private VelocityTokenArgument() {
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
                builder -> builder.cloudSuggestions().toConstant(TYPE));
    }
}
