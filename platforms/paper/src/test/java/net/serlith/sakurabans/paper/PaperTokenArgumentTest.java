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
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.internal.CommandRegistrationHandler;
import org.incendo.cloud.parser.ArgumentParser;
import org.junit.jupiter.api.Test;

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
    void readsOneTokenOfAnyCharacters() throws Exception {
        final StringReader reader = new StringReader("2001:db8::1 1h");

        Assertions.assertThat(PaperTokenArgument.INSTANCE.parse(reader)).isEqualTo("2001:db8::1");
        Assertions.assertThat(reader.getRemaining()).isEqualTo(" 1h");
        Assertions.assertThat(PaperTokenArgument.INSTANCE.parse(new StringReader("#56")))
                .isEqualTo("#56");
        Assertions.assertThat(PaperTokenArgument.INSTANCE.getNativeType())
                .isInstanceOfSatisfying(StringArgumentType.class, type -> Assertions
                        .assertThat(type.getType())
                        .isEqualTo(StringArgumentType.StringType.SINGLE_WORD));
    }
}
