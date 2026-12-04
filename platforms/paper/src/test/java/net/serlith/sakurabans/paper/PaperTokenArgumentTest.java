package net.serlith.sakurabans.paper;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.serlith.sakurabans.core.command.CommandActor;
import net.serlith.sakurabans.core.command.parser.TokenParsers;
import org.assertj.core.api.Assertions;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.SenderMapper;
import org.incendo.cloud.brigadier.CloudBrigadierManager;
import org.incendo.cloud.brigadier.argument.BrigadierMapping;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.internal.CommandRegistrationHandler;
import org.incendo.cloud.parser.ArgumentParser;
import org.junit.jupiter.api.Test;

import java.util.List;

/** Every token parser of the core is mapped to the Paper token type, with Cloud suggestions. */
class PaperTokenArgumentTest {

    @Test
    void mapsEveryTokenParser() {
        final CommandManager<CommandActor> manager = new CommandManager<>(
                ExecutionCoordinator.simpleCoordinator(),
                CommandRegistrationHandler.nullCommandRegistrationHandler()) {
            @Override
            public boolean hasPermission(final CommandActor sender, final String permission) {
                return true;
            }
        };
        final CloudBrigadierManager<CommandActor, CommandActor> brigadier =
                new CloudBrigadierManager<>(manager, SenderMapper.identity());

        PaperTokenArgument.register(brigadier);

        Assertions.assertThat(TokenParsers.CLASSES).isNotEmpty().allSatisfy(type -> {
            final BrigadierMapping<CommandActor, ArgumentParser<CommandActor, Object>,
                    CommandActor> mapping = brigadier.mappings().mapping(cast(type));
            Assertions.assertThat(mapping).as(type.getName()).isNotNull();
            // Both ignore the parser: a constant type, suggestions delegated to Cloud.
            Assertions.assertThat(mapping.mapper().apply(null))
                    .isSameAs(PaperTokenArgument.INSTANCE);
            Assertions.assertThat(mapping.makeSuggestionProvider(null))
                    .isSameAs(BrigadierMapping.delegateSuggestions());
        });
    }

    @SuppressWarnings("unchecked")
    private static Class<ArgumentParser<CommandActor, Object>> cast(final Class<?> type) {
        return (Class<ArgumentParser<CommandActor, Object>>) type;
    }

    @Test
    void clientsAreToldQuotableStrings() {
        Assertions.assertThat(PaperTokenArgument.INSTANCE.getNativeType())
                .isInstanceOfSatisfying(StringArgumentType.class, type -> Assertions
                        .assertThat(type.getType())
                        .isEqualTo(StringArgumentType.StringType.QUOTABLE_PHRASE));
    }

    @Test
    void readsOneTokenOfAnyCharacters() {
        final StringReader reader = new StringReader("2001:db8::1 1h");

        Assertions.assertThat(PaperTokenArgument.INSTANCE.parse(reader)).isEqualTo("2001:db8::1");
        Assertions.assertThat(reader.getRemaining()).isEqualTo(" 1h");
        Assertions.assertThat(PaperTokenArgument.INSTANCE.parse(new StringReader("#56")))
                .isEqualTo("#56");
    }

    /** The token the server reads is the one Cloud reads from the same line afterwards. */
    @Test
    void readsTheSameTokenAsCloudQuotedOrNot() {
        for (final String line : List.of("10.0.0.0/8 -r x", "\"10.0.0.0/8\" -d 1h -r some reason",
                "\"#56\"", "\"server:survival\" --confirm", "\"a\\\"b\" rest", "\"open rest",
                "\"a\"b rest", "half\" rest", "Steve")) {
            final StringReader reader = new StringReader(line);

            Assertions.assertThat(PaperTokenArgument.INSTANCE.parse(reader)).as(line)
                    .isEqualTo(CommandInput.of(line).readString());
        }
    }

    /**
     * Read whole, as the client's string() shows it, so the line reaches Cloud, whose parsers
     * refuse the space with their own message instead of Brigadier's.
     */
    @Test
    void readsQuotedValuesWithSpacesWhole() {
        final StringReader reader = new StringReader("\"Steve Jobs\" -r x");

        Assertions.assertThat(PaperTokenArgument.INSTANCE.parse(reader))
                .isEqualTo("\"Steve Jobs\"");
        Assertions.assertThat(reader.getRemaining()).isEqualTo(" -r x");
    }
}
