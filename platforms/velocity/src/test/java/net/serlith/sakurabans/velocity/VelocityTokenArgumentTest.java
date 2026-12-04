package net.serlith.sakurabans.velocity;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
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

/**
 * Every token parser of the core is mapped to {@code string()}, with Cloud suggestions. On a
 * Cloud Brigadier manager like the one {@code VelocityCommandManager} holds; not on a proxy.
 */
class VelocityTokenArgumentTest {

    @Test
    void mapsEveryTokenParserToQuotableStrings() {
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

        VelocityTokenArgument.register(brigadier);

        Assertions.assertThat(TokenParsers.CLASSES).isNotEmpty().allSatisfy(type -> {
            final BrigadierMapping<CommandActor, ArgumentParser<CommandActor, Object>,
                    CommandActor> mapping = brigadier.mappings().mapping(cast(type));
            Assertions.assertThat(mapping).as(type.getName()).isNotNull();
            // Both ignore the parser: a constant type, suggestions delegated to Cloud.
            Assertions.assertThat(mapping.mapper().apply(null))
                    .isInstanceOfSatisfying(StringArgumentType.class, string -> Assertions
                            .assertThat(string.getType())
                            .isEqualTo(StringArgumentType.StringType.QUOTABLE_PHRASE));
            Assertions.assertThat(mapping.makeSuggestionProvider(null))
                    .isSameAs(BrigadierMapping.delegateSuggestions());
        });
    }

    @SuppressWarnings("unchecked")
    private static Class<ArgumentParser<CommandActor, Object>> cast(final Class<?> type) {
        return (Class<ArgumentParser<CommandActor, Object>>) type;
    }

    /** What the proxy accepts before Cloud sees the line. */
    @Test
    void theProxyTakesSpecialCharactersOnlyInQuotes() throws CommandSyntaxException {
        final StringReader quoted = new StringReader("\"10.0.0.0/8\" -d 1h");
        Assertions.assertThat(VelocityTokenArgument.TYPE.parse(quoted)).isEqualTo("10.0.0.0/8");
        Assertions.assertThat(quoted.getRemaining()).isEqualTo(" -d 1h");

        // Without quotes it stops at the first other character: Brigadier then reports
        // "Expected whitespace to end one argument".
        final StringReader plain = new StringReader("10.0.0.0/8 -d 1h");
        Assertions.assertThat(VelocityTokenArgument.TYPE.parse(plain)).isEqualTo("10.0.0.0");
        Assertions.assertThat(plain.getRemaining()).isEqualTo("/8 -d 1h");
    }
}
