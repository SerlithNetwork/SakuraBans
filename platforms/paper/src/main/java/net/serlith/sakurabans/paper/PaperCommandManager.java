package net.serlith.sakurabans.paper;

import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.serlith.sakurabans.core.command.CommandActor;
import org.incendo.cloud.Command;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.SenderMapper;
import org.incendo.cloud.SenderMapperHolder;
import org.incendo.cloud.brigadier.BrigadierManagerHolder;
import org.incendo.cloud.brigadier.CloudBrigadierCommand;
import org.incendo.cloud.brigadier.CloudBrigadierManager;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.internal.CommandNode;
import org.incendo.cloud.internal.CommandRegistrationHandler;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Cloud on Paper's own Brigadier API. Cloud keeps the commands; {@link #register} copies them
 * into the registrar Paper hands out at start and at every data pack reload.
 */
@SuppressWarnings("UnstableApiUsage")
final class PaperCommandManager extends CommandManager<CommandActor>
        implements BrigadierManagerHolder<CommandActor, CommandSourceStack>,
        SenderMapperHolder<CommandSourceStack, CommandActor> {

    private final String namespace;
    private final SenderMapper<CommandSourceStack, CommandActor> senderMapper;
    private final CloudBrigadierManager<CommandActor, CommandSourceStack> brigadier;

    @SuppressWarnings("this-escape")
    PaperCommandManager(final String namespace, final ExecutionCoordinator<CommandActor> coordinator,
            final SenderMapper<CommandSourceStack, CommandActor> senderMapper, final ComponentLogger logger) {
        // Nothing to do per command: the registrar exists only while Paper's event runs.
        super(coordinator, CommandRegistrationHandler.nullCommandRegistrationHandler());
        this.namespace = namespace.toLowerCase(Locale.ROOT);
        this.senderMapper = senderMapper;
        this.brigadier = new CloudBrigadierManager<>(this, senderMapper);
        this.registerDefaultExceptionHandlers(
                triplet -> triplet.first().sender().audience().sendMessage(Component.text(
                        triplet.first().formatCaption(triplet.second(), triplet.third()), NamedTextColor.RED)),
                pair -> logger.error(pair.first(), pair.second()));
    }

    /** Every command must be in the manager by now: a later one would miss this registrar. */
    void register(final Commands commands) {
        this.lockRegistration();
        final CloudBrigadierCommand<CommandActor, CommandSourceStack> executor =
                new CloudBrigadierCommand<>(this, this.brigadier, this::withoutNamespace);
        for (final CommandNode<CommandActor> root : this.commandTree().rootNodes()) {
            final LiteralCommandNode<CommandSourceStack> node = this.brigadier.literalBrigadierNodeFactory()
                    .createNode(root.component().name(), root, executor,
                            (sender, permission) -> this.testPermission(sender, permission).allowed());
            // Cloud lists the label among the aliases of a root that several commands share.
            final List<String> aliases = root.component().alternativeAliases().stream()
                    .filter(alias -> !alias.equals(root.component().name())).distinct().toList();
            commands.register(node, description(root).orElse(null), aliases);
        }
    }

    // Paper also registers every label as "<plugin>:<label>"; Cloud knows only the bare labels.
    String withoutNamespace(final String line) {
        final String prefix = this.namespace + ":";
        return line.regionMatches(true, 0, prefix, 0, prefix.length()) ? line.substring(prefix.length()) : line;
    }

    // What "/help" of the server shows: the first command found under the root, or else the root's own text.
    private static Optional<String> description(final CommandNode<CommandActor> node) {
        final Command<CommandActor> command = node.command();
        if (command != null) {
            final String own = command.commandDescription().description().textDescription();
            final String text = own.isEmpty() ? command.rootComponent().description().textDescription() : own;
            return text.isEmpty() ? Optional.empty() : Optional.of(text);
        }
        return node.children().stream().map(PaperCommandManager::description).flatMap(Optional::stream).findFirst();
    }

    @Override
    public boolean hasPermission(final CommandActor sender, final String permission) {
        return sender.hasPermission(permission);
    }

    @Override
    public boolean hasBrigadierManager() {
        return true;
    }

    @Override
    public CloudBrigadierManager<CommandActor, CommandSourceStack> brigadierManager() {
        return this.brigadier;
    }

    @Override
    public SenderMapper<CommandSourceStack, CommandActor> senderMapper() {
        return this.senderMapper;
    }
}
