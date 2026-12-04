package net.serlith.sakurabans.core.command.parser;

import net.serlith.sakurabans.core.command.CommandActor;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.command.TestCommandManager;
import org.assertj.core.api.Assertions;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.parser.ArgumentParser;
import org.incendo.cloud.parser.standard.StringParser;
import org.junit.jupiter.api.Test;

import java.util.List;

/** {@link TokenParser} reads like a single-word {@link StringParser}, quotes included. */
class TokenParserTest {

    private final CommandContext<CommandActor> context =
            new CommandContext<>(FakeCommandActor.theConsole(), new TestCommandManager());

    private List<Object> read(final ArgumentParser<CommandActor, String> parser,
            final String line) {
        final CommandInput input = CommandInput.of(line);
        return List.of(parser.parse(this.context, input).parsedValue().orElseThrow(),
                input.remainingInput());
    }

    @Test
    void readsOneTokenLikeSingleWordStrings() {
        final StringParser<CommandActor> string =
                new StringParser<>(StringParser.StringMode.SINGLE);
        final TokenParser token = new TokenParser();
        for (final String line : List.of("Steve rest", "#56", "2001:db8::1 1h",
                "limits:groups server:survival", "https://example.org/clip?a=b",
                "\"quoted words\" rest", "'single' rest")) {
            Assertions.assertThat(this.read(token, line)).as(line)
                    .isEqualTo(this.read(string, line));
        }
        Assertions.assertThat(this.read(token, "\"quoted words\" rest"))
                .containsExactly("\"quoted", " words\" rest");
    }
}
