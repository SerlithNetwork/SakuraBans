package net.serlith.sakurabans.core.command.parser;

import net.serlith.sakurabans.core.command.CommandActor;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.parser.ArgumentParseResult;
import org.incendo.cloud.parser.ArgumentParser;
import org.incendo.cloud.parser.ParserDescriptor;
import org.incendo.cloud.parser.standard.IntegerParser;

/**
 * The page of a list that also takes flags: an integer parser would read the flag as the
 * page ({@code /history Steve --scope global}), so a flag in its place leaves the page at 1.
 */
public final class PageParser implements ArgumentParser<CommandActor, Integer> {

    private final IntegerParser<CommandActor> page = new IntegerParser<>(1, Integer.MAX_VALUE);

    public static ParserDescriptor<CommandActor, Integer> descriptor() {
        return ParserDescriptor.of(new PageParser(), Integer.class);
    }

    @Override
    public ArgumentParseResult<Integer> parse(final CommandContext<CommandActor> context,
            final CommandInput input) {
        if (input.peekString().startsWith("-")) {
            return ArgumentParseResult.success(1);
        }
        return this.page.parse(context, input);
    }
}
