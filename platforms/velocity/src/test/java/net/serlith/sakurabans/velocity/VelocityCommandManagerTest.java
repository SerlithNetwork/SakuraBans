package net.serlith.sakurabans.velocity;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.plugin.PluginContainer;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.serlith.sakurabans.core.command.CommandActor;
import net.serlith.sakurabans.core.command.parser.TokenParser;
import org.assertj.core.api.Assertions;
import org.incendo.cloud.SenderMapper;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** What the manager registers with the proxy's command manager, on a fake of it; not on a proxy. */
class VelocityCommandManagerTest {

    private record Meta(List<String> aliases, Object plugin) {
    }

    // Keyed by the root label, like the proxy: registering a label again replaces it.
    private final Map<String, BrigadierCommand> commands = new LinkedHashMap<>();
    private final Map<String, Meta> metas = new LinkedHashMap<>();
    private final List<String> unregistered = new ArrayList<>();
    private final List<String> ran = new ArrayList<>();

    private final PluginContainer plugin = proxy(PluginContainer.class, (method, arguments) -> {
        throw new UnsupportedOperationException(method);
    });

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
            return true;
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

    private interface Answer {
        Object answer(String method, Object[] arguments);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(final Class<T> type, final Answer answer) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, arguments) -> {
            if (method.getName().equals("hashCode")) {
                return System.identityHashCode(proxy);
            }
            if (method.getName().equals("equals")) {
                return proxy == arguments[0];
            }
            return answer.answer(method.getName(), arguments);
        });
    }

    private CommandManager proxyCommands() {
        return proxy(CommandManager.class, (method, arguments) -> switch (method) {
            case "metaBuilder" -> this.metaBuilder();
            case "unregister" -> {
                this.unregistered.add((String) arguments[0]);
                this.commands.remove((String) arguments[0]);
                yield null;
            }
            case "register" -> {
                final BrigadierCommand command = (BrigadierCommand) arguments[1];
                this.commands.put(command.getNode().getLiteral(), command);
                this.metas.put(command.getNode().getLiteral(), ((MetaHolder) Proxy.getInvocationHandler(arguments[0])).meta());
                yield null;
            }
            default -> throw new UnsupportedOperationException(method);
        });
    }

    private static final class MetaHolder implements java.lang.reflect.InvocationHandler {
        private final Meta meta;

        MetaHolder(final Meta meta) {
            this.meta = meta;
        }

        Meta meta() {
            return this.meta;
        }

        @Override
        public Object invoke(final Object proxy, final java.lang.reflect.Method method, final Object[] arguments) {
            throw new UnsupportedOperationException(method.getName());
        }
    }

    private CommandMeta.Builder metaBuilder() {
        final List<String> aliases = new ArrayList<>();
        final Object[] owner = new Object[1];
        final CommandMeta.Builder[] self = new CommandMeta.Builder[1];
        self[0] = proxy(CommandMeta.Builder.class, (method, arguments) -> switch (method) {
            case "aliases" -> {
                aliases.addAll(List.of((String[]) arguments[0]));
                yield self[0];
            }
            case "plugin" -> {
                owner[0] = arguments[0];
                yield self[0];
            }
            case "build" -> Proxy.newProxyInstance(CommandMeta.class.getClassLoader(), new Class<?>[] {CommandMeta.class},
                    new MetaHolder(new Meta(List.copyOf(aliases), owner[0])));
            default -> throw new UnsupportedOperationException(method);
        });
        return self[0];
    }

    private VelocityCommandManager manager() {
        final VelocityCommandManager manager = new VelocityCommandManager(this.plugin, this.proxyCommands(),
                ExecutionCoordinator.simpleCoordinator(), SenderMapper.create(source -> this.actor, mapped -> null),
                ComponentLogger.logger("test"));
        VelocityTokenArgument.register(manager.brigadierManager());
        return manager;
    }

    private void execute(final String line) throws CommandSyntaxException {
        final CommandDispatcher<CommandSource> dispatcher = new CommandDispatcher<>();
        this.commands.values().forEach(command -> dispatcher.getRoot().addChild(command.getNode()));
        dispatcher.execute(line, null);
    }

    @Test
    void registersCommandsWithTheirAliasesForThePlugin() throws CommandSyntaxException {
        final VelocityCommandManager manager = this.manager();

        manager.command(manager.commandBuilder("ban", "b").required("target", TokenParser.descriptor())
                .handler(context -> this.ran.add("ban " + context.get("target"))));

        Assertions.assertThat(this.commands).containsOnlyKeys("ban");
        Assertions.assertThat(this.metas.get("ban").aliases()).containsExactly("b");
        Assertions.assertThat(this.metas.get("ban").plugin()).isSameAs(this.plugin);
        Assertions.assertThat(this.unregistered).containsExactly("ban", "b");
        Assertions.assertThat(this.commands.get("ban").getNode().getChild("target")).isInstanceOfSatisfying(
                ArgumentCommandNode.class, target -> Assertions.assertThat(target.getType()).isSameAs(VelocityTokenArgument.TYPE));

        this.execute("ban \"#56\"");
        Assertions.assertThat(this.ran).containsExactly("ban #56");
    }

    /** One Cloud command per subcommand: the last registration of a root carries them all. */
    @Test
    void rootsAreReplacedWithEverySubcommandSoFar() throws CommandSyntaxException {
        final VelocityCommandManager manager = this.manager();

        manager.command(manager.commandBuilder("sb").literal("help").handler(context -> this.ran.add("help")));
        manager.command(manager.commandBuilder("sb").literal("reload").handler(context -> this.ran.add("reload")));

        Assertions.assertThat(this.commands).containsOnlyKeys("sb");
        Assertions.assertThat(this.commands.get("sb").getNode().getChildren()).extracting(child -> child.getName())
                .containsExactlyInAnyOrder("help", "reload");
        this.execute("sb help");
        this.execute("sb reload");
        Assertions.assertThat(this.ran).containsExactly("help", "reload");
    }

    @Test
    void tokenArgumentsAreQuotableStrings() {
        Assertions.assertThat(VelocityTokenArgument.TYPE).isInstanceOfSatisfying(StringArgumentType.class,
                type -> Assertions.assertThat(type.getType()).isEqualTo(StringArgumentType.StringType.QUOTABLE_PHRASE));
    }
}
