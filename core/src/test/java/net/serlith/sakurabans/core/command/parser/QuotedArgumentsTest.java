package net.serlith.sakurabans.core.command.parser;

import net.serlith.sakurabans.core.command.CommandActor;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.message.MessageKey;
import org.assertj.core.api.Assertions;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.parser.ArgumentParseResult;
import org.incendo.cloud.parser.ArgumentParser;
import org.incendo.cloud.suggestion.Suggestion;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * The arguments of {@link TokenParsers} in double quotes, as a client types the values
 * {@code string()} refuses otherwise, and without them, as a console may.
 */
class QuotedArgumentsTest extends CommandTest {

    private static final String UUID = "8667ba71-b85a-4004-af54-457a9734eed7";

    @Override
    protected String configYaml() {
        return
                """
                scopes:
                  categories:
                    pvp: [kitpvp]
                """;
    }

    private Map<String, ArgumentParser<CommandActor, ?>> parsers() {
        final ScopeParser scope = new ScopeParser(this.scopes);
        final TargetParser target = new TargetParser(this.platform, this.names, this.lifecycle,
                this.displayIds, this.config);
        return Map.of(
                "target", target,
                "target-or-page", new TargetOrPageParser(target),
                "scope", scope,
                "config", scope.configDescriptor().parser(),
                "filter", scope.filterDescriptor().parser(),
                "duration", new DurationParser(),
                "token", new TokenParser());
    }

    private ArgumentParseResult<?> parse(final ArgumentParser<CommandActor, ?> parser,
            final String line) {
        final CommandInput input = CommandInput.of(line);
        final ArgumentParseResult<?> result = parser.parse(
                new CommandContext<>(this.console, this.manager), input);
        if (result.parsedValue().isPresent()) {
            Assertions.assertThat(input.remainingInput()).as(line).isEqualTo(" rest");
        } else {
            Assertions.assertThat(input.remainingInput()).as(line).isEqualTo(line);
        }
        return result;
    }

    @Test
    void theParserListIsTheOneTested() {
        Assertions.assertThat(this.parsers().values()).extracting(Object::getClass)
                .containsExactlyInAnyOrderElementsOf(List.copyOf(TokenParsers.CLASSES));
    }

    @Test
    void quotedAndUnquotedFormsParseToTheSameValue() {
        final Map<String, List<String>> values = Map.of(
                "target", List.of("#12", "10.0.0.0/8", "10.20.*.*", "2001:db8::1", "203.0.113.7",
                        "Steve", UUID),
                "target-or-page", List.of("#12", "10.0.0.0/8", "203.0.113.7", "Steve", UUID),
                "scope", List.of("server:survival", "category:pvp", "global"),
                "config", List.of("server:survival", "category:pvp", "global"),
                "filter", List.of("server:survival", "all", "global"),
                "duration", List.of("1h", "1d12h", "1.5h", "30m"),
                "token", List.of("#12", "limits:groups", "2001:db8::1",
                        "https://example.org/clip?a=b"));

        this.parsers().forEach((name, parser) -> {
            for (final String value : values.get(name)) {
                final Object plain = this.parse(parser, value + " rest").parsedValue()
                        .orElseThrow(() -> new AssertionError(name + " " + value));
                final ArgumentParseResult<?> quoted =
                        this.parse(parser, QuotedTokens.quote(value) + " rest");

                Assertions.<Object>assertThat(quoted.parsedValue().orElse(null))
                        .as(name + " \"" + value + "\"").isEqualTo(plain);
            }
        });
    }

    @Test
    void wrongValuesFailAsTheirOwnKind() {
        Assertions.assertThat(this.parse(this.parsers().get("target"), "\"seventeen_letters\" rest")
                .failure().orElseThrow()).isInstanceOf(TargetParser.TargetException.class);
        Assertions.assertThat(this.parse(this.parsers().get("duration"), "\"soon\" rest")
                .failure()).get().isInstanceOf(DurationParser.DurationException.class);
        Assertions.assertThat(this.parse(this.parsers().get("scope"), "\"all\" rest").failure())
                .get().isInstanceOf(ScopeParser.ScopeException.class);
    }

    @Test
    void wrongValuesAreShownWithoutTheirQuotes() {
        this.run(this.console, "ban \"seventeen_letters\" -r x");
        Assertions.assertThat(this.console.last()).isEqualTo(this.prefix() + this.rendered(
                MessageKey.COMMAND_CAPTION_SAKURABANS_TARGET, "input", "seventeen_letters"));
    }

    @Test
    void everyParserRefusesQuotedValuesWithSpaces() {
        this.parsers().forEach((name, parser) -> {
            for (final String line : List.of("\"10.0.0.0/8 x\" rest", "\"open", "\"a\"b rest")) {
                Assertions.assertThat(this.parse(parser, line).failure()).as(name + " " + line)
                        .get().isInstanceOf(QuotedTokens.QuoteException.class);
            }
        });
    }

    @Test
    void flagsMayFollowQuotedValues() {
        this.run(this.console, "ban \"10.0.0.0/8\" -d 1h -r some reason");

        Assertions.assertThat(this.console.last()).contains("10.0.0.0/8");
        Assertions.assertThat(this.punishments.activeRanges(this.now.get()).join())
                .singleElement().satisfies(ban -> {
                    Assertions.assertThat(ban.reason()).isEqualTo("some reason");
                    Assertions.assertThat(ban.expiresAt())
                            .contains(ban.createdAt().plus(Duration.ofHours(1)));
                });
    }

    @Test
    void theConsoleMayLeaveTheQuotesOut() {
        this.run(this.console, "ban 10.0.0.0/8 -r x");
        Assertions.assertThat(this.console.last()).contains("10.0.0.0/8");
        Assertions.assertThat(this.punishments.activeRanges(this.now.get()).join()).hasSize(1);
        this.run(this.console, "unban \"10.0.0.0/8\"");
        Assertions.assertThat(this.console.last()).contains("10.0.0.0/8");
        Assertions.assertThat(this.punishments.activeRanges(this.now.get()).join()).isEmpty();
    }

    @Test
    void freeTextKeepsItsQuotes() {
        this.run(this.console, "ban \"10.0.0.0/8\" -r \"some\" reason");

        Assertions.assertThat(this.punishments.activeRanges(this.now.get()).join())
                .singleElement().satisfies(ban -> Assertions.assertThat(ban.reason())
                        .isEqualTo("\"some\" reason"));
    }

    @Test
    void theRefusalSaysWhy() {
        this.run(this.console, "ban \"Steve Jobs\" -r x");
        Assertions.assertThat(this.console.last()).isEqualTo(this.prefix() + this.rendered(
                MessageKey.COMMAND_CAPTION_SAKURABANS_QUOTE, "input", "\"Steve"));

        this.run(this.console, "sakurabans edit 73 scope \"server:sur vival\"");
        Assertions.assertThat(this.console.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_SAKURABANS_QUOTE, "input", "\"server:sur"));
    }

    private List<String> suggest(final String input) {
        return this.manager.suggestionFactory().suggestImmediately(this.console, input).list()
                .stream().map(Suggestion::suggestion).toList();
    }

    @Test
    void argumentsSuggestInQuotesWhatNeedsThem() {
        this.names.put(STEVE, "Steve");
        this.names.put(ALEX, "*Alex");

        Assertions.assertThat(this.suggest("sakurabans edit 73 scope "))
                .contains("global", "\"server:kitpvp\"", "\"category:pvp\"")
                .doesNotContain("server:kitpvp", "\"global\"");
        Assertions.assertThat(this.suggest("sakurabans edit 73 scope ser"))
                .containsExactlyInAnyOrder("\"server:kitpvp\"", "\"server:lobby\"");
        Assertions.assertThat(this.suggest("sakurabans edit 73 scope \"ser"))
                .containsExactlyInAnyOrder("\"server:kitpvp\"", "\"server:lobby\"");
        Assertions.assertThat(this.suggest("sakurabans edit 73 scope \"server:k"))
                .containsExactly("\"server:kitpvp\"");
        Assertions.assertThat(this.suggest("sakurabans edit 73 scope \"glo"))
                .containsExactly("\"global\"");
        Assertions.assertThat(this.suggest("sakurabans templates list "))
                .contains("global", "\"server:kitpvp\"").doesNotContain("local");
        Assertions.assertThat(this.suggest("ban ")).contains("Steve", "\"*Alex\"");
        Assertions.assertThat(this.suggest("ban St")).containsExactly("Steve");
        // A name that starts with '-' is only taken in quotes, so it is suggested in them.
        this.names.put(MOD, "-Dash");
        Assertions.assertThat(this.suggest("ban ")).contains("\"-Dash\"")
                .doesNotContain("-Dash");
        Assertions.assertThat(this.suggest("ban \"-D")).containsExactly("\"-Dash\"");
        Assertions.assertThat(this.suggest("ban \"St")).containsExactly("\"Steve\"");
        Assertions.assertThat(this.suggest("tempban Steve ")).contains("1h", "7d");
        Assertions.assertThat(this.suggest("tempban Steve \"1")).contains("\"1h\"");
    }

    @Test
    void flagValuesAreSuggestedWithoutQuotes() {
        Assertions.assertThat(this.suggest("ban Steve --scope "))
                .contains("global", "server:kitpvp", "category:pvp").doesNotContain("all");
        Assertions.assertThat(this.suggest("unban Steve --scope "))
                .contains("all", "server:kitpvp");
        Assertions.assertThat(this.suggest("ban Steve --scope \"server:k"))
                .containsExactly("\"server:kitpvp\"");
        Assertions.assertThat(this.suggest("ban Steve -d ")).contains("1h", "7d");
    }
}
