package net.serlith.sakurabans.core.command.parser;

import io.leangen.geantyref.TypeToken;
import net.serlith.sakurabans.api.model.AddressStrictness;
import net.serlith.sakurabans.core.command.CommandActor;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.parser.ArgumentParseResult;
import org.incendo.cloud.parser.ArgumentParser;
import org.incendo.cloud.parser.ParserDescriptor;
import org.incendo.cloud.parser.standard.EnumParser;
import org.incendo.cloud.parser.standard.IntegerParser;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.incendo.cloud.type.Either;

/**
 * What may follow the target of {@code /alts}: an address strictness, or the page when it is
 * a number ({@code /alts Steve 2}, {@code /alts Steve strict 2}). Anything else gets the
 * strictness' error, which lists the choices. Its values are word() characters only.
 */
public final class StrictnessOrPageParser
        implements ArgumentParser<CommandActor, Either<AddressStrictness, Integer>> {

    private final EnumParser<CommandActor, AddressStrictness> strictness =
            new EnumParser<>(AddressStrictness.class);
    private final IntegerParser<CommandActor> page = new IntegerParser<>(1, Integer.MAX_VALUE);

    public static ParserDescriptor<CommandActor, Either<AddressStrictness, Integer>> descriptor() {
        return ParserDescriptor.of(new StrictnessOrPageParser(),
                new TypeToken<Either<AddressStrictness, Integer>>() { });
    }

    @Override
    public ArgumentParseResult<Either<AddressStrictness, Integer>> parse(
            final CommandContext<CommandActor> context, final CommandInput input) {
        final String token = input.peekString();
        if (!token.isEmpty() && token.chars().allMatch(Character::isDigit)) {
            return this.page.parse(context, input).mapSuccess(Either::ofFallback);
        }
        return this.strictness.parse(context, input).mapSuccess(Either::ofPrimary);
    }

    @Override
    public SuggestionProvider<CommandActor> suggestionProvider() {
        return this.strictness.suggestionProvider();
    }
}
