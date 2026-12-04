package net.serlith.sakurabans.core.command.parser;

import net.serlith.sakurabans.core.command.CommandActor;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.command.TestCommandManager;
import org.assertj.core.api.Assertions;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.parser.ArgumentParseResult;
import org.incendo.cloud.parser.ArgumentParser;
import org.incendo.cloud.parser.standard.StringParser;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * {@link TokenParser} reads like a single-word {@link StringParser}, minus the double quotes
 * around a value ({@link QuotedTokens}).
 */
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
                "'single' rest", "half\" rest")) {
            Assertions.assertThat(this.read(token, line)).as(line)
                    .isEqualTo(this.read(string, line));
        }
    }

    @Test
    void takesValuesOutOfTheirQuotes() {
        final TokenParser token = new TokenParser();

        Assertions.assertThat(this.read(token, "\"limits:groups\" server:survival"))
                .containsExactly("limits:groups", " server:survival");
        Assertions.assertThat(this.read(token, "\"#56\"")).containsExactly("#56", "");
        Assertions.assertThat(this.read(token, "\"Steve\" -r x")).containsExactly("Steve", " -r x");
        Assertions.assertThat(this.read(token, "\"\" rest")).containsExactly("", " rest");
    }

    @Test
    void refusesQuotesThatDoNotCloseAtTheTokensEnd() {
        final TokenParser token = new TokenParser();
        for (final String line : List.of("\"quoted words\" rest", "\"open", "\"", "\"a\"b",
                "\"a\\\"")) {
            final CommandInput input = CommandInput.of(line);
            final ArgumentParseResult<String> result = token.parse(this.context, input);

            Assertions.assertThat(result.failure()).as(line).get()
                    .isInstanceOf(QuotedTokens.QuoteException.class);
            Assertions.assertThat(input.remainingInput()).as("nothing is consumed")
                    .isEqualTo(line);
        }
    }

    @Test
    void unquotesWithBrigadiersEscapes() {
        Assertions.assertThat(QuotedTokens.unquote("plain")).contains("plain");
        Assertions.assertThat(QuotedTokens.unquote("")).contains("");
        Assertions.assertThat(QuotedTokens.unquote("half\"")).contains("half\"");
        Assertions.assertThat(QuotedTokens.unquote("mid\"dle\"")).contains("mid\"dle\"");
        Assertions.assertThat(QuotedTokens.unquote("\"a:b\"")).contains("a:b");
        // \" and \\ are the escapes; any other backslash stays.
        Assertions.assertThat(QuotedTokens.unquote("\"a\\\"b\"")).contains("a\"b");
        Assertions.assertThat(QuotedTokens.unquote("\"a\\\\b\"")).contains("a\\b");
        Assertions.assertThat(QuotedTokens.unquote("\"a\\\\\"")).contains("a\\");
        Assertions.assertThat(QuotedTokens.unquote("\"a\\\\\\\"b\"")).contains("a\\\"b");
        Assertions.assertThat(QuotedTokens.unquote("\"a\\nb\"")).contains("a\\nb");
        // Only one pair is removed.
        Assertions.assertThat(QuotedTokens.unquote("\"\\\"a\\\"\"")).contains("\"a\"");

        Assertions.assertThat(QuotedTokens.unquote("\"")).isEmpty();
        Assertions.assertThat(QuotedTokens.unquote("\"a")).isEmpty();
        Assertions.assertThat(QuotedTokens.unquote("\"a\\\"")).isEmpty();
        Assertions.assertThat(QuotedTokens.unquote("\"a\"b\"")).isEmpty();
    }

    @Test
    void quotesWhatStringRefusesAndBack() {
        for (final String plain : List.of("Steve", "Steve_99", "203.0.113.7", "1.5h", "a-b+c",
                "8667ba71-b85a-4004-af54-457a9734eed7")) {
            Assertions.assertThat(QuotedTokens.plain(plain)).as(plain).isTrue();
        }
        for (final String special : List.of("#12", "10.0.0.0/8", "10.20.*.*", "2001:db8::1",
                "server:survival", "limits:groups", "https://example.org/clip?a=b", "a\"b",
                "a\\b", "")) {
            Assertions.assertThat(QuotedTokens.plain(special)).as(special).isFalse();
            Assertions.assertThat(QuotedTokens.unquote(QuotedTokens.quote(special))).as(special)
                    .contains(special);
        }
        Assertions.assertThat(QuotedTokens.quote("server:survival"))
                .isEqualTo("\"server:survival\"");
        Assertions.assertThat(QuotedTokens.quote("a\"b\\c")).isEqualTo("\"a\\\"b\\\\c\"");
    }

    @Test
    void suggestsInQuotesWhenNeededOrOpened() {
        final List<String> values = List.of("global", "server:survival");

        Assertions.assertThat(QuotedTokens.suggestions(values, CommandInput.of("")))
                .containsExactly("global", "\"server:survival\"");
        Assertions.assertThat(QuotedTokens.suggestions(values, CommandInput.of("ser")))
                .containsExactly("global", "\"server:survival\"");
        Assertions.assertThat(QuotedTokens.suggestions(values, CommandInput.of("\"ser")))
                .containsExactly("\"global\"", "\"server:survival\"");
        Assertions.assertThat(QuotedTokens.flagSuggestions(values, CommandInput.of("")))
                .containsExactly("global", "server:survival");
        Assertions.assertThat(QuotedTokens.flagSuggestions(values, CommandInput.of("\"ser")))
                .containsExactly("\"global\"", "\"server:survival\"");
        Assertions.assertThat(QuotedTokens.typed("\"Ste")).isEqualTo("Ste");
        Assertions.assertThat(QuotedTokens.typed("\"Steve\"")).isEqualTo("Steve");
        Assertions.assertThat(QuotedTokens.typed("\"")).isEmpty();
        Assertions.assertThat(QuotedTokens.typed("Ste")).isEqualTo("Ste");
    }

    @Test
    void platformTokensEndLikeCloudsUnlessQuotedValuesHoldSpaces() {
        for (final String line : List.of("Steve rest", "#56", "2001:db8::1 1h",
                "\"10.0.0.0/8\" -d 1h", "\"a\\\"b\" rest", "\"open rest", "\"a\"b rest",
                "half\" rest\"", "")) {
            Assertions.assertThat(line.substring(0, QuotedTokens.end(line, 0))).as(line)
                    .isEqualTo(CommandInput.of(line).peekString());
        }
        // As string() reads it, so Brigadier lets the line through and Cloud refuses it.
        Assertions.assertThat(QuotedTokens.end("\"Steve Jobs\" -r x", 0)).isEqualTo(12);
        Assertions.assertThat(QuotedTokens.end("ban \"a b\"", 4)).isEqualTo(9);
        Assertions.assertThat(QuotedTokens.end("ban Steve -r x", 4)).isEqualTo(9);
    }
}
