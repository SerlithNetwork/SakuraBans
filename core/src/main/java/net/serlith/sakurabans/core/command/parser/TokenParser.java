package net.serlith.sakurabans.core.command.parser;

import net.serlith.sakurabans.core.command.CommandActor;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.parser.ArgumentParseResult;
import org.incendo.cloud.parser.ArgumentParser;
import org.incendo.cloud.parser.ParserDescriptor;

/**
 * One whitespace-delimited token, read like a single-word {@code StringParser} (quotes are kept),
 * but its own class so the platforms can map it to a Brigadier type that accepts any character
 * ({@link TokenParsers}). For ids, setting keys, addresses and links.
 */
public final class TokenParser implements ArgumentParser<CommandActor, String> {

    public static ParserDescriptor<CommandActor, String> descriptor() {
        return ParserDescriptor.of(new TokenParser(), String.class);
    }

    @Override
    public ArgumentParseResult<String> parse(final CommandContext<CommandActor> context,
            final CommandInput input) {
        return ArgumentParseResult.success(input.readString());
    }
}
