package net.serlith.sakurabans.velocity;

import com.google.common.base.Preconditions;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.plugin.PluginContainer;
import net.serlith.sakurabans.core.command.CommandActor;
import org.incendo.cloud.Command;
import org.incendo.cloud.brigadier.CloudBrigadierCommand;
import org.incendo.cloud.component.CommandComponent;
import org.incendo.cloud.internal.CommandRegistrationHandler;
import org.jspecify.annotations.Nullable;

final class VelocityCommandRegistration implements CommandRegistrationHandler<CommandActor> {

    private final PluginContainer plugin;
    private final CommandManager proxyCommands;
    private @Nullable VelocityCommandManager manager;

    VelocityCommandRegistration(final PluginContainer plugin, final CommandManager proxyCommands) {
        this.plugin = plugin;
        this.proxyCommands = proxyCommands;
    }

    // The manager passes this handler to its super constructor, so it can't be a constructor argument.
    void initialize(final VelocityCommandManager manager) {
        this.manager = manager;
    }

    /*
     * Called once per Cloud command. The node is built from the whole root, so each call of a
     * root replaces the proxy's command with one that has every subcommand registered so far.
     */
    @Override
    public boolean registerCommand(final Command<CommandActor> command) {
        final VelocityCommandManager manager = Preconditions.checkNotNull(this.manager, "manager");
        final CommandComponent<CommandActor> root = command.rootComponent();
        final BrigadierCommand node = new BrigadierCommand(manager.brigadierManager().literalBrigadierNodeFactory()
                .createNode(root.name(), command, new CloudBrigadierCommand<CommandActor, CommandSource>(manager,
                        manager.brigadierManager())));
        final String[] aliases = root.alternativeAliases().toArray(String[]::new);
        this.proxyCommands.unregister(root.name());
        for (final String alias : aliases) {
            this.proxyCommands.unregister(alias);
        }
        this.proxyCommands.register(this.proxyCommands.metaBuilder(node).aliases(aliases).plugin(this.plugin).build(), node);
        return true;
    }
}
