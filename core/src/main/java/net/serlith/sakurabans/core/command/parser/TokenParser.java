package net.serlith.sakurabans.core.command.parser;

import net.serlith.sakurabans.core.command.CommandActor;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.parser.ArgumentParseResult;
import org.incendo.cloud.parser.ArgumentParser;
import org.incendo.cloud.parser.ParserDescriptor;

import java.util.Optional;

/**
 * One whitespace-delimited token of any characters, without the double quotes it may be written
 * in ({@link QuotedTokens}). Its own class so the platforms can map it to a Brigadier type
 * ({@link TokenParsers}). For ids, setting keys, addresses and links.
 */
public final class TokenParser implements ArgumentParser<CommandActor, String> {

    public static ParserDescriptor<CommandActor, String> descriptor() {
        return ParserDescriptor.of(new TokenParser(), String.class);
    }

    @Override
    public ArgumentParseResult<String> parse(final CommandContext<CommandActor> context,
            final CommandInput input) {
        final String raw = input.peekString();
        final Optional<String> token = QuotedTokens.unquote(raw);
        if (token.isEmpty()) {
            return QuotedTokens.failure(context, raw);
        }
        input.readString();
        return ArgumentParseResult.success(token.get());
    }
}
