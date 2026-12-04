package net.serlith.sakurabans.core.bootstrap;

import net.serlith.sakurabans.core.SakuraApi;
import net.serlith.sakurabans.core.SakuraBansCore;
import net.serlith.sakurabans.core.concurrent.LifecycleState;
import net.serlith.sakurabans.core.configuration.ConfigException;
import net.serlith.sakurabans.core.player.SakuraPlayerService;

import java.time.InstantSource;
import java.util.Optional;

public final class CoreBootstrap {

    private CoreBootstrap() {
    }

    /**
     * {@link #create}, but a failure is logged instead of thrown, and empty: the platform's
     * plugin stays loaded and does nothing, and the server keeps running.
     */
    public static Optional<SakuraBansCore> createOrReport(final CoreEnvironment environment) {
        try {
            return Optional.of(create(environment));
        } catch (final RuntimeException | LinkageError e) {
            // The configuration's errors are logged already, each with its key path.
            if (!(e.getCause() instanceof ConfigException)) {
                environment.logger().error("SakuraBans could not start", e);
            }
            final String message = e.getMessage();
            environment.logger().error("SakuraBans failed to start: {}",
                    message == null ? e.getClass().getSimpleName() : message);
            environment.logger().error(SakuraBansCore.NOT_RUNNING);
            return Optional.empty();
        }
    }

    /**
     * Throws {@link IllegalStateException} after logging every error if the configuration is
     * invalid. A {@code config.yml} with errors doesn't count: it is set aside and the
     * defaults are used ({@code ConfigService.loadForStart}).
     */
    public static SakuraBansCore create(final CoreEnvironment environment)
            throws IllegalStateException {
        return create(environment, InstantSource.system());
    }

    public static SakuraBansCore create(final CoreEnvironment environment,
            final InstantSource clock) throws IllegalStateException {
        return create(new CoreComponents(environment, clock));
    }

    static SakuraBansCore create(final CoreComponents components)
            throws IllegalStateException {
        try {
            components.config().loadForStart();
        } catch (final ConfigException e) {
            components.environment().logger().error(e.getMessage());
            throw new IllegalStateException(
                    "SakuraBans can't start: the configuration has errors (see above)", e);
        }
        components.messages().load();
        components.lifecycle().advance(LifecycleState.NEW, LifecycleState.CREATED);
        return new SakuraBansCore(components.environment().logger(), components.lifecycle(),
                components.platform(), components.executors(), components.config(),
                components.messages(), components.storage(), components.databaseClock(),
                new SakuraBansCore.Services(components.notifications(), components.sweeper(),
                        components.punishmentService(),
                        components.loginGate(), components.chatGate(),
                        components.commands(), components.scopeService(), components.sync(),
                        components.syncReceiver(), components.allowList(), components.ranges(),
                        components.templates(),
                        components.warningActions(),
                        components.displayIds(), components.lockdowns(), components.webhooks(),
                        components.settingsService(), components.messageTemplates(),
                        components.editorClient(), components.editorWatcher(),
                        components.registry(), components.presence(),
                        new SakuraApi(components.punishmentService(),
                                new SakuraPlayerService(components.players(),
                                        components.clock(), components.altService()),
                                components.scopeService(), components.events(),
                                components.integrations(), components.templates(),
                                components.allowList(), components.formatter(),
                                components.playerData()),
                        components.altAutoBans(), components.counts(),
                        components.placeholderValues(), components.placeholderBridges(),
                        components.geoip(), components.permissions()));
    }
}
