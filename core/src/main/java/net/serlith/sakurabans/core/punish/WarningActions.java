package net.serlith.sakurabans.core.punish;

import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.serlith.sakurabans.api.event.EventPriority;
import net.serlith.sakurabans.api.event.Subscription;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.core.configuration.ConfigService;
import net.serlith.sakurabans.core.event.SakuraEventBus;
import net.serlith.sakurabans.core.event.SakuraPunishmentCreatedEvent;
import net.serlith.sakurabans.core.platform.Platform;
import net.serlith.sakurabans.core.player.NameCache;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

public final class WarningActions {

    private final SakuraEventBus events;
    private final ConfigService config;
    private final Platform platform;
    private final NameCache names;
    private final ComponentLogger logger;
    private final AtomicReference<@Nullable Subscription> subscription = new AtomicReference<>();

    public WarningActions(final SakuraEventBus events, final ConfigService config,
            final Platform platform, final NameCache names, final ComponentLogger logger) {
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
        final Map<Integer, List<String>> actions = this.config.settings().warnings().actions();
        if (!actions.isEmpty()) {
            this.reached(punishment, count, actions);
        }
    }

    private void reached(final Punishment punishment, final long count,
            final Map<Integer, List<String>> actions) {
        final List<String> commands = actions.get((int) Math.min(count, Integer.MAX_VALUE));
        if (commands == null || commands.isEmpty()) {
            return;
        }
        final Map<String, String> values =
                new HashMap<>(ConsoleActions.values(punishment, this.names::name));
        values.put("count", Long.toString(count));
        ConsoleActions.run(this.platform, commands, values, this.logger,
                count + " warnings");
    }
}
