package net.serlith.sakurabans.core;

import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.serlith.sakurabans.api.SakuraBans;
import net.serlith.sakurabans.api.SakuraBansApi;
import net.serlith.sakurabans.core.admin.*;
import net.serlith.sakurabans.core.alts.SakuraAllowListService;
import net.serlith.sakurabans.core.command.SakuraCommands;
import net.serlith.sakurabans.core.concurrent.Lifecycle;
import net.serlith.sakurabans.core.concurrent.LifecycleState;
import net.serlith.sakurabans.core.concurrent.SakuraExecutors;
import net.serlith.sakurabans.core.configuration.ConfigService;
import net.serlith.sakurabans.core.configuration.ReloadResult;
import net.serlith.sakurabans.core.enforce.*;
import net.serlith.sakurabans.core.geoip.GeoIpService;
import net.serlith.sakurabans.core.message.MessageService;
import net.serlith.sakurabans.core.notify.NotificationService;
import net.serlith.sakurabans.core.notify.WebhookService;
import net.serlith.sakurabans.core.permission.PermissionService;
import net.serlith.sakurabans.core.placeholder.PlaceholderBridges;
import net.serlith.sakurabans.core.placeholder.PlaceholderValues;
import net.serlith.sakurabans.core.platform.LatePlatform;
import net.serlith.sakurabans.core.platform.Platform;
import net.serlith.sakurabans.core.player.OnlinePresence;
import net.serlith.sakurabans.core.punish.*;
import net.serlith.sakurabans.core.scope.SakuraScopeService;
import net.serlith.sakurabans.core.storage.DatabaseClock;
import net.serlith.sakurabans.core.storage.DisplayIdCodec;
import net.serlith.sakurabans.core.storage.StorageService;
import net.serlith.sakurabans.core.sync.SyncService;
import net.serlith.sakurabans.core.template.SakuraTemplateService;
import net.serlith.sakurabans.core.util.BuildConstants;
import net.serlith.sakurabans.core.util.Futures;
import net.serlith.sakurabans.core.util.ReleaseChannel;

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class SakuraBansCore {

    private static final Duration SHUTDOWN_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration PRESENCE_TIMEOUT = Duration.ofSeconds(5);
    public static final String NOT_RUNNING =
            "SakuraBans is not running on this server; fix the problem and restart.";

    private final ComponentLogger logger;
    private final Lifecycle lifecycle;
    private final LatePlatform platform;
    private final SakuraExecutors executors;
    private final ConfigService config;
    private final MessageService messages;
    private final StorageService storage;
    private final DatabaseClock databaseClock;
    private final Services services;

    public record Services(NotificationService notifications, ExpirySweeper sweeper,
            SakuraPunishmentService punishments, LoginGate loginGate, ChatGate chatGate,
            SakuraCommands commands, SakuraScopeService scopes, SyncService sync,
            SyncReceiver syncReceiver,
            SakuraAllowListService allowList, ActiveRangeCache ranges,
            SakuraTemplateService templates,
            WarningActions warningActions,
            DisplayIdCodec displayIds, LockdownService lockdowns, WebhookService webhooks,
            SakuraSettingsService settings, SakuraMessageTemplateService messageTemplates,
            EditorClient editorClient, EditorWatcher editorWatcher, InstanceRegistry registry,
            OnlinePresence presence, SakuraApi api, AltAutoBans altAutoBans,
            PunishmentCounts counts,
            PlaceholderValues placeholders, PlaceholderBridges placeholderBridges,
            GeoIpService geoip, PermissionService permissions) {
    }

    public SakuraBansCore(final ComponentLogger logger, final Lifecycle lifecycle,
            final LatePlatform platform, final SakuraExecutors executors,
            final ConfigService config, final MessageService messages,
            final StorageService storage, final DatabaseClock databaseClock,
            final Services services) {
        this.logger = logger;
        this.lifecycle = lifecycle;
        this.platform = platform;
        this.executors = executors;
        this.config = config;
        this.messages = messages;
        this.storage = storage;
        this.databaseClock = databaseClock;
        this.services = services;
    }

    /**
     * {@link #start}, but a failure is logged instead of thrown, and false: the platform's
     * plugin stays loaded without its listeners, and every command answers that the start
     * failed. A plugin that throws while it is enabled is unloaded with its commands still
     * registered, which crashes Paper at the first use of one.
     */
    public boolean startOrReport(final Platform platform) {
        try {
            this.start(platform);
            return true;
        } catch (final RuntimeException | LinkageError e) {
            this.logger.error("SakuraBans could not start", e);
            final String message = e.getMessage();
            this.logger.error("SakuraBans failed to start: {}",
                    message == null ? e.getClass().getSimpleName() : message);
            this.logger.error(NOT_RUNNING);
            return false;
        }
    }

    public void start(final Platform platform) {
        this.lifecycle.advance(LifecycleState.CREATED, LifecycleState.STARTING);
        try {
            this.platform.bind(platform);
            this.services.permissions().started();
            this.storage.start();
            Futures.logged(this.databaseClock.checkHostClock(), this.logger,
                    "compare this server's clock with the database's").exceptionally(
                            failure -> Duration.ZERO).join();
            this.services.displayIds().load().join();
            this.services.settings().reload().join();
            this.services.messageTemplates().reload().join();
            OverrideCount.of(this.services.settings(), this.services.messageTemplates())
                    .log(this.logger);
            this.services.lockdowns().reload().join();
            this.services.allowList().reload().join();
            this.services.ranges().reload().join();
            this.services.templates().start().join();
            this.services.warningActions().start();
            this.services.sync().start(this.services.syncReceiver());
            this.services.notifications().start();
            this.services.altAutoBans().start();
            this.services.webhooks().start();
            this.services.sweeper().start();
            this.services.counts().start();
            this.services.geoip().start();
            this.services.editorWatcher().start();
            this.services.registry().start().join();
            // After the registry: the rows carry its id. Logs its own failure.
            this.services.presence().start().join();
            SakuraBans.register(this.services.api());
            this.services.scopes().checkServerName();
        } catch (final RuntimeException | Error e) {
            this.lifecycle.failStart();
            this.stop();
            throw e;
        }
        this.lifecycle.advance(LifecycleState.STARTING, LifecycleState.RUNNING);
        this.logger.info("SakuraBans {} ({}) enabled on {}", BuildConstants.VERSION,
                BuildConstants.GIT_COMMIT, platform.platformVersion());
        final ReleaseChannel channel = ReleaseChannel.current();
        if (!channel.stable()) {
            this.logger.warn("This is a {} build: expect bugs.{}", channel.label(),
                    channel.migratesSchema() ? ""
                            : " Its database isn't updated by later builds; it has to be"
                                    + " dropped when the schema changes.");
        }
        Futures.logged(this.services.altAutoBans().pending().thenAccept(pending -> {
            if (pending) {
                this.logger.warn("alts.auto-ban is {} but does nothing until the console runs"
                        + " /sb accept alts once (it bans accounts nobody looked at, and a shared"
                        + " address can link innocent players)",
                        this.config.settings().alts().autoBan());
            }
        }), this.logger, "check whether automatic alt bans were accepted");
    }

    public ReloadResult reload() {
        if (!this.lifecycle.running()) {
            throw new IllegalStateException("can't reload while " + this.lifecycle.state());
        }
        final ReloadResult result = this.config.reload();
        if (result instanceof ReloadResult.Reloaded) {
            this.messages.load();
            this.services.scopes().checkServerName();
        }
        return result;
    }

    public void stop() {
        if (!this.lifecycle.advanceTo(LifecycleState.STOPPING)) {
            return;
        }
        SakuraBans.unregister(this.services.api());
        this.services.placeholderBridges().stop();
        this.services.counts().stop();
        this.services.geoip().stop();
        this.services.lockdowns().stop();
        this.services.sync().stop();
        this.services.sweeper().stop();
        this.services.notifications().stop();
        this.services.altAutoBans().stop();
        this.services.webhooks().stop();
        this.services.editorWatcher().stop();
        this.services.registry().stop();
        this.forgetOnlinePlayers();
        this.services.editorClient().stop();
        this.services.warningActions().stop();
        if (!this.executors.shutdown(SHUTDOWN_TIMEOUT)) {
            this.logger.warn("Background tasks didn't finish within {} s and were interrupted",
                    SHUTDOWN_TIMEOUT.toSeconds());
        }
        // After the worker: queued writes still had their connections.
        this.storage.stop();
        this.lifecycle.advance(LifecycleState.STOPPING, LifecycleState.STOPPED);
        this.logger.info("SakuraBans {} disabled", BuildConstants.VERSION);
    }

    // Waited for: the worker takes no new task once it shuts down, and the next start of
    // this server may be far away.
    private void forgetOnlinePlayers() {
        try {
            this.services.presence().stop().get(PRESENCE_TIMEOUT.toMillis(),
                    TimeUnit.MILLISECONDS);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (final ExecutionException | TimeoutException e) {
            this.logger.warn("Couldn't remove this server's players from the list of online"
                    + " players; the other servers ignore them once it has been down for {}"
                    + " min: {}", InstanceRegistry.ALIVE.toMinutes(), e.toString());
        }
    }

    public LifecycleState state() {
        return this.lifecycle.state();
    }

    public LoginGate loginGate() {
        return this.services.loginGate();
    }

    public ChatGate chatGate() {
        return this.services.chatGate();
    }

    public SakuraCommands commands() {
        return this.services.commands();
    }

    public SakuraPunishmentService punishments() {
        return this.services.punishments();
    }

    public SakuraBansApi api() {
        return this.services.api();
    }

    public PlaceholderValues placeholders() {
        return this.services.placeholders();
    }

    public PlaceholderBridges placeholderBridges() {
        return this.services.placeholderBridges();
    }
}
