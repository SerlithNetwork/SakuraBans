package net.serlith.sakurabans.core.punish;

import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.serlith.sakurabans.api.event.EventPriority;
import net.serlith.sakurabans.api.event.Subscription;
import net.serlith.sakurabans.api.model.CompositeVictim;
import net.serlith.sakurabans.api.model.PlayerOperator;
import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.core.configuration.ConfigService;
import net.serlith.sakurabans.core.configuration.settings.ActionRunner;
import net.serlith.sakurabans.core.configuration.settings.Settings;
import net.serlith.sakurabans.core.event.SakuraEventBus;
import net.serlith.sakurabans.core.event.SakuraPunishmentCreatedEvent;
import net.serlith.sakurabans.core.platform.Platform;
import net.serlith.sakurabans.core.player.NameCache;
import net.serlith.sakurabans.core.storage.repository.PunishmentRepository;
import net.serlith.sakurabans.core.sync.SyncPacket;
import net.serlith.sakurabans.core.sync.SyncService;
import net.serlith.sakurabans.core.util.Futures;
import org.jspecify.annotations.Nullable;

import java.time.InstantSource;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

public final class WarningActions {

    private final SakuraEventBus events;
    private final ConfigService config;
    private final Platform platform;
    private final NameCache names;
    private final PunishmentRepository punishments;
    private final Enforcer enforcer;
    private final SyncService sync;
    private final InstantSource clock;
    private final ComponentLogger logger;
    private final AtomicReference<@Nullable Subscription> subscription = new AtomicReference<>();

    public WarningActions(final SakuraEventBus events, final ConfigService config,
            final Platform platform, final NameCache names,
            final PunishmentRepository punishments, final Enforcer enforcer,
            final SyncService sync, final InstantSource clock, final ComponentLogger logger) {
        this.punishments = punishments;
        this.enforcer = enforcer;
        this.sync = sync;
        this.clock = clock;
        this.events = events;
        this.config = config;
        this.platform = platform;
        this.names = names;
        this.logger = logger;
    }

    public void start() {
        final Subscription previous = this.subscription.getAndSet(this.events.subscribe(
                SakuraPunishmentCreatedEvent.class, EventPriority.MONITOR, this::created));
        if (previous != null) {
            previous.unsubscribe();
        }
    }

    public void stop() {
        final Subscription current = this.subscription.getAndSet(null);
        if (current != null) {
            current.unsubscribe();
        }
    }

    private void created(final SakuraPunishmentCreatedEvent event) {
        final Punishment punishment = event.punishment();
        // Counted by the insert, in its transaction: a count taken afterwards can give two
        // simultaneous warnings the same number. Null when the victim isn't an account.
        final Long count = event.activeWarnings();
        if (punishment.type() != PunishmentType.WARN || count == null) {
            return;
        }
        final Settings.Warnings warnings = this.config.settings().warnings();
        if (!warnings.actions().isEmpty()) {
            this.reached(punishment, count, warnings);
        }
    }

    private void reached(final Punishment punishment, final long count,
            final Settings.Warnings warnings) {
        final List<String> commands =
                warnings.actions().get((int) Math.min(count, Integer.MAX_VALUE));
        if (commands == null || commands.isEmpty()) {
            return;
        }
        final Map<String, String> values =
                new HashMap<>(ConsoleActions.values(punishment, this.names::name));
        values.put("count", Long.toString(count));
        final UUID operator = warnings.actionsRunAs() == ActionRunner.OPERATOR
                && punishment.operator() instanceof PlayerOperator player ? player.uuid() : null;
        for (final String command : commands) {
            final String filled = ConsoleActions.fill(command, values);
            try {
                // Offline here (or another instance's operator): the console runs it.
                if (operator == null || !this.platform.dispatchPlayerCommand(operator, filled)) {
                    this.platform.dispatchConsoleCommand(filled);
                }
            } catch (final RuntimeException e) {
                this.logger.warn("The action '{}' of {} warnings failed", filled, count, e);
            }
        }
        final UUID warned = switch (punishment.victim()) {
            case PlayerVictim player -> player.uuid();
            case CompositeVictim composite -> composite.uuid();
            default -> null;
        };
        if (warnings.deleteAfterAction() && warned != null) {
            this.supersede(warned, punishment.id());
        }
    }

    /** The warnings that were counted end, so the next warning counts from one. */
    private void supersede(final UUID warned, final long upToId) {
        Futures.logged(this.punishments.supersedeWarnings(warned, upToId, this.clock.instant())
                .thenCompose(ended -> {
                    if (ended.isEmpty()) {
                        return CompletableFuture.<Void>completedFuture(null);
                    }
                    this.sync.publish(new SyncPacket.PunishmentsEndedPacket(
                            ended.stream().map(Punishment::id).toList()));
                    return CompletableFuture.allOf(ended.stream().map(this.enforcer::ended)
                            .toArray(CompletableFuture[]::new));
                }), this.logger, "end the warnings of " + warned + " after their action");
    }
}
