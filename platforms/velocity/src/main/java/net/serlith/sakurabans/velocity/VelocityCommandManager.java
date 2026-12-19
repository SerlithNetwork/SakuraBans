package net.serlith.sakurabans.velocity;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.plugin.PluginContainer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.serlith.sakurabans.core.command.CommandActor;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.SenderMapper;
import org.incendo.cloud.SenderMapperHolder;
import org.incendo.cloud.brigadier.BrigadierManagerHolder;
import org.incendo.cloud.brigadier.CloudBrigadierManager;
import org.incendo.cloud.execution.ExecutionCoordinator;

/** Cloud on Velocity's own command API: every command becomes a {@code BrigadierCommand} of the proxy. */
final class VelocityCommandManager extends CommandManager<CommandActor>
        implements BrigadierManagerHolder<CommandActor, CommandSource>, SenderMapperHolder<CommandSource, CommandActor> {

    private final SenderMapper<CommandSource, CommandActor> senderMapper;
    private final CloudBrigadierManager<CommandActor, CommandSource> brigadier;

    @SuppressWarnings("this-escape")
    VelocityCommandManager(final PluginContainer plugin, final com.velocitypowered.api.command.CommandManager proxyCommands,
            final ExecutionCoordinator<CommandActor> coordinator, final SenderMapper<CommandSource, CommandActor> senderMapper,
            final ComponentLogger logger) {
        super(coordinator, new VelocityCommandRegistration(plugin, proxyCommands));
        this.senderMapper = senderMapper;
        this.brigadier = new CloudBrigadierManager<>(this, senderMapper);
        ((VelocityCommandRegistration) this.commandRegistrationHandler()).initialize(this);
        this.registerDefaultExceptionHandlers(
                triplet -> triplet.first().sender().audience().sendMessage(Component.text(
                        triplet.first().formatCaption(triplet.second(), triplet.third()), NamedTextColor.RED)),
                pair -> logger.error(pair.first(), pair.second()));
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
    public CloudBrigadierManager<CommandActor, CommandSource> brigadierManager() {
        return this.brigadier;
    }

    @Override
    public SenderMapper<CommandSource, CommandActor> senderMapper() {
        return this.senderMapper;
    }
}
