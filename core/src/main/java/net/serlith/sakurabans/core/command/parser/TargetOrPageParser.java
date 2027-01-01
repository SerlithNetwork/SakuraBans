package net.serlith.sakurabans.core.command.parser;

import io.leangen.geantyref.TypeToken;
import net.serlith.sakurabans.core.command.CommandActor;
import net.serlith.sakurabans.core.model.TargetInput;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.parser.ArgumentParseResult;
import org.incendo.cloud.parser.ArgumentParser;
import org.incendo.cloud.parser.ParserDescriptor;
import org.incendo.cloud.parser.standard.IntegerParser;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.incendo.cloud.type.Either;

/**
 * The first argument of a list that is the sender's own without a target ({@code /warns}): a
 * target, or the page of the own list when it is a number ({@code /warns 2}). A flag in its
 * place leaves it at the own list's first page. A name of digits only is taken in quotes.
 */
public final class TargetOrPageParser
        implements ArgumentParser<CommandActor, Either<TargetInput, Integer>> {

    private final TargetParser target;
    private final IntegerParser<CommandActor> page = new IntegerParser<>(1, Integer.MAX_VALUE);

    public TargetOrPageParser(final TargetParser target) {
        this.target = target;
    }

    public ParserDescriptor<CommandActor, Either<TargetInput, Integer>> descriptor() {
        return ParserDescriptor.of(this, new TypeToken<>() { });
    }

    @Override
    public ArgumentParseResult<Either<TargetInput, Integer>> parse(
            final CommandContext<CommandActor> context, final CommandInput input) {
        final String token = input.peekString();
        if (token.startsWith("-")) {
            return ArgumentParseResult.success(Either.ofFallback(1));
        }
        if (!token.isEmpty() && token.chars().allMatch(Character::isDigit)) {
            return this.page.parse(context, input).mapSuccess(Either::ofFallback);
        }
        return this.target.parse(context, input).mapSuccess(Either::ofPrimary);
    }

    @Override
    public SuggestionProvider<CommandActor> suggestionProvider() {
        return this.target.suggestionProvider();
    }
}
