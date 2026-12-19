package net.serlith.sakurabans.paper;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.serlith.sakurabans.core.command.CommandActor;
import net.serlith.sakurabans.core.command.parser.TokenParser;
import org.assertj.core.api.Assertions;
import org.incendo.cloud.SenderMapper;
import org.incendo.cloud.description.Description;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.parser.standard.StringParser;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** What the manager hands to Paper's registrar, on the registrar's own types; not on a server. */
class PaperCommandManagerTest {

    private record Registered(LiteralCommandNode<CommandSourceStack> node, String description, Collection<String> aliases) {
    }

    private final List<Registered> registered = new ArrayList<>();
    private final List<String> ran = new ArrayList<>();
    private final Set<String> denied = new java.util.HashSet<>();

    private final CommandActor actor = new CommandActor() {
        @Override
        public Audience audience() {
            return Audience.empty();
        }

        @Override
        public String name() {
            return "tester";
        }

        @Override
        public Optional<UUID> uuid() {
            return Optional.empty();
        }

        @Override
        public boolean console() {
            return true;
        }

        @Override
        public boolean hasPermission(final String node) {
            return !PaperCommandManagerTest.this.denied.contains(node);
        }

        @Override
        public Optional<Locale> locale() {
            return Optional.empty();
        }

        @Override
        public Optional<String> currentServer() {
            return Optional.empty();
        }
    };

    // A new registrar each time, as Paper hands one out per event.
    @SuppressWarnings("unchecked")
    private Commands registrar() {
        return (Commands) Proxy.newProxyInstance(Commands.class.getClassLoader(), new Class<?>[] {Commands.class},
                (proxy, method, arguments) -> {
                    if (!method.getName().equals("register") || arguments.length != 3) {
                        throw new UnsupportedOperationException(method.toString());
                    }
                    this.registered.add(new Registered((LiteralCommandNode<CommandSourceStack>) arguments[0],
                            (String) arguments[1], (Collection<String>) arguments[2]));
                    return Set.of();
                });
    }

    private PaperCommandManager manager() {
        final PaperCommandManager manager = new PaperCommandManager("SakuraBans", ExecutionCoordinator.simpleCoordinator(),
                SenderMapper.create(source -> this.actor, mapped -> null), ComponentLogger.logger("test"));
        PaperTokenArgument.register(manager.brigadierManager());
        manager.command(manager.commandBuilder("ban", Description.of("Bans a player"), "b")
                .permission("test.ban")
                .required("target", TokenParser.descriptor())
                .optional("reason", StringParser.greedyStringParser())
                .handler(context -> this.ran.add("ban " + context.get("target") + " "
                        + context.<String>optional("reason").orElse("-"))));
        manager.command(manager.commandBuilder("sb").literal("help").commandDescription(Description.of("Shows the help"))
                .handler(context -> this.ran.add("help")));
        manager.command(manager.commandBuilder("sb").literal("reload").handler(context -> this.ran.add("reload")));
        return manager;
    }

    private CommandDispatcher<CommandSourceStack> dispatcher() {
        final CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        this.registered.forEach(entry -> dispatcher.getRoot().addChild(entry.node()));
        return dispatcher;
    }

    @Test
    void registersEveryRootWithItsAliasesAndDescription() {
        this.manager().register(this.registrar());

        Assertions.assertThat(this.registered).extracting(entry -> entry.node().getLiteral())
                .containsExactlyInAnyOrder("ban", "sb");
        final Registered ban = this.registered.stream().filter(entry -> entry.node().getLiteral().equals("ban"))
                .findFirst().orElseThrow();
        Assertions.assertThat(ban.aliases()).containsExactly("b");
        Assertions.assertThat(ban.description()).isEqualTo("Bans a player");
        final Registered sb = this.registered.stream().filter(entry -> entry.node().getLiteral().equals("sb"))
                .findFirst().orElseThrow();
        Assertions.assertThat(sb.aliases()).isEmpty();
        Assertions.assertThat(sb.description()).isEqualTo("Shows the help");
        Assertions.assertThat(sb.node().getChildren()).extracting(child -> child.getName())
                .containsExactlyInAnyOrder("help", "reload");
    }

    @Test
    void tokenArgumentsKeepThePaperTokenType() {
        this.manager().register(this.registrar());

        final CommandNode<CommandSourceStack> ban = this.dispatcher().getRoot().getChild("ban");
        Assertions.assertThat(ban.getChild("target")).isInstanceOfSatisfying(ArgumentCommandNode.class,
                target -> Assertions.assertThat(target.getType()).isSameAs(PaperTokenArgument.INSTANCE));
    }

    @Test
    void theRegisteredNodesRunTheCloudCommands() throws CommandSyntaxException {
        this.manager().register(this.registrar());
        final CommandDispatcher<CommandSourceStack> dispatcher = this.dispatcher();

        dispatcher.execute("ban #56 some reason", null);
        dispatcher.execute("ban \"10.0.0.0/8\"", null);
        dispatcher.execute("sb help", null);

        Assertions.assertThat(this.ran).containsExactly("ban #56 some reason", "ban 10.0.0.0/8 -", "help");
    }

    @Test
    void nodesAreHiddenFromSendersWithoutTheirPermission() {
        this.denied.add("test.ban");
        this.manager().register(this.registrar());
        final CommandDispatcher<CommandSourceStack> dispatcher = this.dispatcher();

        Assertions.assertThat(dispatcher.getRoot().getChild("ban").canUse(null)).isFalse();
        Assertions.assertThat(dispatcher.getRoot().getChild("sb").canUse(null)).isTrue();
    }

    /** Paper registers "sakurabans:ban" next to "ban"; Cloud is given the bare label. */
    @Test
    void labelsLoseTheirNamespace() {
        final PaperCommandManager manager = this.manager();

        Assertions.assertThat(manager.withoutNamespace("sakurabans:ban Steve x:y")).isEqualTo("ban Steve x:y");
        Assertions.assertThat(manager.withoutNamespace("SakuraBans:ban")).isEqualTo("ban");
        Assertions.assertThat(manager.withoutNamespace("ban sakurabans:x")).isEqualTo("ban sakurabans:x");
        Assertions.assertThat(manager.withoutNamespace("other:ban Steve")).isEqualTo("other:ban Steve");
    }

    /** A data pack reload fires the event again with a new, empty registrar. */
    @Test
    void registersEverythingAgainOnEveryEvent() {
        final PaperCommandManager manager = this.manager();

        manager.register(this.registrar());
        manager.register(this.registrar());

        Assertions.assertThat(this.registered).extracting(entry -> entry.node().getLiteral())
                .containsExactlyInAnyOrder("ban", "sb", "ban", "sb");
    }

    @Test
    void commandsCantBeAddedAfterTheFirstEvent() {
        final PaperCommandManager manager = this.manager();
        manager.register(this.registrar());

        Assertions.assertThatThrownBy(() -> manager.command(manager.commandBuilder("late").handler(context -> { })))
                .isInstanceOf(IllegalStateException.class);
    }
}
