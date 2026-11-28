package net.serlith.sakurabans.fidorial;

import fr.fidorial.command.CommandRegistry;
import fr.fidorial.command.CommandSource;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.serlith.sakurabans.core.command.CommandActor;
import org.apiguardian.api.API;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.SenderMapper;
import org.incendo.cloud.SenderMapperHolder;
import org.incendo.cloud.brigadier.BrigadierManagerHolder;
import org.incendo.cloud.brigadier.CloudBrigadierManager;
import org.incendo.cloud.execution.ExecutionCoordinator;

final class FidorialCommandManager<C extends CommandActor> extends CommandManager<C>
        implements BrigadierManagerHolder<C, CommandSource>,
        SenderMapperHolder<CommandSource, C> {

    private final SenderMapper<CommandSource, C> senderMapper;
    private final CloudBrigadierManager<C, CommandSource> brigadier;

    @SuppressWarnings("this-escape")
    FidorialCommandManager(final String namespace, final CommandRegistry registry,
                           final ExecutionCoordinator<C> coordinator,
                           final SenderMapper<CommandSource, C> senderMapper,
                           final ComponentLogger logger) {
        super(coordinator, new FidorialPluginRegistrationHandler<>(namespace, registry));
        this.senderMapper = senderMapper;
        this.brigadier = new CloudBrigadierManager<>(this, senderMapper);
        ((FidorialPluginRegistrationHandler<C>) this.commandRegistrationHandler()).initialize(this);
        this.registerDefaultExceptionHandlers(
                triplet -> triplet.first().sender().audience().sendMessage(Component.text(
                        triplet.first().formatCaption(triplet.second(), triplet.third()),
                        NamedTextColor.RED)),
                pair -> logger.error(pair.first(), pair.second()));
    }

    @Override
    public boolean hasPermission(final C sender, final String permission) {
        return sender.hasPermission(permission);
    }

    /**
     * {@inheritDoc}
     *
     * <p>This will always return true for {@link FidorialCommandManager}s.</p>
     *
     * @return {@code true}
     * @since 2.0.0
     */
    @API(status = API.Status.STABLE, since = "2.0.0")
    @Override
    public boolean hasBrigadierManager() {
        return true;
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     *     {@link FidorialCommandManager}s always use Brigadier for registration,
     *     so the aforementioned check is not needed.
     * </p>
     *
     * @return {@inheritDoc}
     * @since 1.2.0
     */
    @API(status = API.Status.STABLE, since = "2.0.0")
    @Override
    public CloudBrigadierManager<C, CommandSource> brigadierManager() {
        return this.brigadier;
    }

    @Override
    public SenderMapper<CommandSource, C> senderMapper() {
        return this.senderMapper;
    }

}
