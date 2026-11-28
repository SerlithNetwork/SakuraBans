package net.serlith.sakurabans.core.notify;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.serlith.sakurabans.api.event.EventPriority;
import net.serlith.sakurabans.api.event.PunishmentCreatedEvent;
import net.serlith.sakurabans.api.event.PunishmentRevokedEvent;
import net.serlith.sakurabans.api.event.Subscription;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.model.Visibility;
import net.serlith.sakurabans.api.player.AltEntry;
import net.serlith.sakurabans.core.configuration.ConfigService;
import net.serlith.sakurabans.core.event.SakuraEventBus;
import net.serlith.sakurabans.core.event.SakuraPunishmentRevokedEvent;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.message.MessageService;
import net.serlith.sakurabans.core.message.Placeholders;
import net.serlith.sakurabans.core.model.ActorSources;
import net.serlith.sakurabans.core.model.PlayerCounts;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.platform.OnlinePlayer;
import net.serlith.sakurabans.core.platform.Platform;
import net.serlith.sakurabans.core.player.NameCache;
import net.serlith.sakurabans.core.punish.PunishmentCounts;
import net.serlith.sakurabans.core.util.Futures;
import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

public final class NotificationService {

    private static final Duration ALT_NOTICE_REPEAT = Duration.ofMinutes(30);

    private final Platform platform;
    private final MessageService messages;
    private final Placeholders placeholders;
    private final NameCache names;
    private final ConfigService config;
    private final SakuraEventBus events;
    private final Throttle throttle;
    private final Executor worker;
    private final InstantSource clock;
    private final PunishmentCounts counts;
    private final ComponentLogger logger;
    private final List<Subscription> subscriptions = new ArrayList<>();

    public NotificationService(final Platform platform, final MessageService messages,
            final Placeholders placeholders, final NameCache names, final ConfigService config,
            final SakuraEventBus events, final Throttle throttle, final Executor worker,
            final InstantSource clock, final PunishmentCounts counts,
            final ComponentLogger logger) {
        this.platform = platform;
        this.messages = messages;
        this.placeholders = placeholders;
        this.names = names;
        this.config = config;
        this.events = events;
        this.throttle = throttle;
        this.worker = worker;
        this.clock = clock;
        this.counts = counts;
        this.logger = logger;
    }

    public void start() {
        this.subscriptions.add(this.events.subscribe(PunishmentCreatedEvent.class,
                EventPriority.MONITOR, event -> this.created(event.punishment())));
        this.subscriptions.add(this.events.subscribe(PunishmentRevokedEvent.class,
                EventPriority.MONITOR, event -> this.revoked(event.punishment(),
                        event instanceof SakuraPunishmentRevokedEvent own
                                ? own.visibility()
                                : Visibility.NORMAL)));
    }

    public void stop() {
        this.subscriptions.forEach(Subscription::unsubscribe);
        this.subscriptions.clear();
    }

    public void created(final Punishment punishment) {
        if (punishment.visibility() == Visibility.QUIET
                || ActorSources.AUTO.equals(punishment.source())) {
            return;
        }
        final PunishmentType type = punishment.type();
        final MessageKey key = switch (type) {
            case BAN -> MessageKey.NOTIFY_BAN;
            case MUTE -> MessageKey.NOTIFY_MUTE;
            case WARN -> MessageKey.NOTIFY_WARN;
            case KICK -> MessageKey.NOTIFY_KICK;
        };
        this.announce(punishment, key, punishment.visibility(), switch (punishment.visibility()) {
            case NORMAL -> List.of(Permissions.notify(type));
            case SILENT -> List.of(Permissions.notifySilent(type));
            case HIDDEN, QUIET -> null;
        });
    }

    public void altsAutoBanned(final Punishment ban, final List<String> names) {
        if (ban.visibility() == Visibility.QUIET || names.isEmpty()) {
            return;
        }
        this.withCounts(ban, MessageKey.NOTIFY_ALTS_AUTO_BANNED, counts -> {
            final Renderer renderer = (locale, showAddresses) -> this.messages.render(
                    MessageKey.NOTIFY_ALTS_AUTO_BANNED, locale,
                    this.punishmentTags(ban, counts, locale, showAddresses),
                    Placeholder.unparsed("count", Integer.toString(names.size())),
                    Placeholder.unparsed("names", String.join(", ", names)),
                    Placeholder.component("silent", ban.visibility() == Visibility.NORMAL
                            ? Component.empty()
                            : this.messages.render(MessageKey.NOTIFY_SILENT_TAG, locale)));
            this.async(() -> {
                switch (ban.visibility()) {
                    case NORMAL -> this.send(Permissions.notify(PunishmentType.BAN), renderer);
                    case SILENT ->
                            this.send(Permissions.notifySilent(PunishmentType.BAN), renderer);
                    default -> this.toConsole(renderer);
                }
            });
        });
    }

    public void revoked(final Punishment punishment, final Visibility visibility) {
        if (visibility == Visibility.QUIET) {
            return;
        }
        final PunishmentType type = punishment.type();
        final MessageKey key = switch (type) {
            case BAN -> MessageKey.NOTIFY_UNBAN;
            case MUTE -> MessageKey.NOTIFY_UNMUTE;
            case WARN -> MessageKey.NOTIFY_UNWARN;
            case KICK -> throw new IllegalArgumentException("a kick can't be revoked");
        };
        this.announce(punishment, key, visibility, switch (visibility) {
            case NORMAL -> List.of(Permissions.notifyRevoke(type));
            case SILENT -> List.of(Permissions.notifyRevoke(type), Permissions.notifySilent(type));
            case HIDDEN, QUIET -> null;
        });
    }

    public void attemptedJoin(final String name, final Punishment ban,
            final @Nullable String country) {
        if (!this.joinNoticeDue(name)) {
            return;
        }
        this.withCounts(ban, MessageKey.NOTIFY_ATTEMPT_JOIN, counts -> this.async(() ->
                this.send(Permissions.NOTIFY_ATTEMPT_JOIN, (locale, showAddresses) ->
                        this.messages.render(MessageKey.NOTIFY_ATTEMPT_JOIN, locale,
                                this.punishmentTags(ban, counts, locale, showAddresses),
                                Placeholder.unparsed("name", name),
                                Placeholders.country(country)))));
    }

    public void attemptedGeoIp(final String name, final @Nullable String country) {
        if (!this.joinNoticeDue(name)) {
            return;
        }
        this.async(() -> this.send(Permissions.NOTIFY_ATTEMPT_JOIN, (locale, showAddresses) ->
                this.messages.render(MessageKey.NOTIFY_ATTEMPT_GEOIP, locale,
                        Placeholder.unparsed("name", name), Placeholders.country(country != null
                                ? country
                                : this.messages.renderPlain(MessageKey.GEOIP_UNKNOWN_COUNTRY,
                                        locale)))));
    }

    private boolean joinNoticeDue(final String name) {
        return this.throttle.tryAcquire("join:" + name.toLowerCase(Locale.ROOT),
                this.config.settings().notifications().attemptThrottle());
    }

    public void joinedWithAlts(final UUID uuid, final String name, final List<AltEntry> alts,
            final @Nullable List<AltEntry> visible, final int limit,
            final @Nullable String country) {
        if (!this.throttle.tryAcquire("alts:" + uuid, ALT_NOTICE_REPEAT)) {
            return;
        }
        this.async(() -> {
            final Renderer all = this.altsNotice(name, alts, limit, country);
            final Renderer shown = visible == null ? null
                    : this.altsNotice(name, visible, limit, country);
            final boolean censor = this.config.settings().display().censorIpAddresses();
            for (final OnlinePlayer player : this.platform.onlinePlayers()) {
                if (!player.hasPermission(Permissions.ALTS_NOTIFY)) {
                    continue;
                }
                final Renderer renderer = player.hasPermission(Permissions.ALTS_VIEW_HIDDEN)
                        ? all : shown;
                if (renderer != null) {
                    player.sendMessage(renderer.render(
                            player.locale().orElseGet(this.messages::defaultLocale),
                            !censor || player.hasPermission(Permissions.VIEW_IPS)));
                }
            }
            this.toConsole(all);
        });
    }

    private Renderer altsNotice(final String name, final List<AltEntry> alts, final int limit,
            final @Nullable String country) {
        return (locale, showAddresses) -> {
            final List<Component> names = new ArrayList<>();
            for (final AltEntry alt : alts.subList(0, Math.min(limit, alts.size()))) {
                names.add(this.messages.render(alt.activePunishments().isEmpty()
                                ? MessageKey.NOTIFY_ALTS_NAME
                                : MessageKey.NOTIFY_ALTS_PUNISHED_NAME, locale,
                        Placeholder.unparsed("name", alt.account().name())));
            }
            return this.messages.render(MessageKey.NOTIFY_ALTS_JOIN, locale,
                    Placeholder.unparsed("name", name),
                    Placeholder.unparsed("count", Integer.toString(alts.size())),
                    Placeholder.component("alts", Component.join(JoinConfiguration.commas(true),
                            names)),
                    Placeholders.country(country));
        };
    }

    public void attemptedChat(final OnlinePlayer player, final Punishment mute,
            final String message) {
        if (!this.throttle.tryAcquire("chat:" + player.uuid(),
                this.config.settings().notifications().attemptThrottle())) {
            return;
        }
        this.async(() -> this.send(Permissions.NOTIFY_ATTEMPT_CHAT, (locale, showAddresses) ->
                this.messages.render(MessageKey.NOTIFY_ATTEMPT_CHAT, locale,
                        this.punishmentTags(mute, this.counts.cached(player.uuid())
                                .orElse(null), locale, showAddresses),
                        Placeholder.unparsed("name", player.name()),
                        Placeholder.unparsed("message", message))));
    }

    @FunctionalInterface
    private interface Renderer {
        Component render(Locale locale, boolean showAddresses);
    }

    private void announce(final Punishment punishment, final MessageKey key,
            final Visibility visibility, final @Nullable List<String> permissions) {
        this.withCounts(punishment, key, counts -> {
            final Renderer renderer = (locale, showAddresses) -> this.messages.render(key,
                    locale, this.punishmentTags(punishment, counts, locale, showAddresses),
                    Placeholder.component("silent", visibility == Visibility.NORMAL
                            ? Component.empty()
                            : this.messages.render(MessageKey.NOTIFY_SILENT_TAG, locale)));
            if (permissions == null) {
                this.toConsole(renderer);
            } else {
                this.send(permissions, renderer);
            }
        });
    }

    private void withCounts(final Punishment punishment, final MessageKey key,
            final Consumer<@Nullable PlayerCounts> then) {
        final Optional<UUID> player = Placeholders.countedPlayer(punishment);
        final Optional<PlayerCounts> cached = player.flatMap(this.counts::cached);
        if (player.isEmpty() || cached.isPresent()
                || !this.messages.uses(key, Placeholders.PLAYER_COUNT_TAGS)) {
            then.accept(cached.orElse(null));
            return;
        }
        Futures.logged(this.counts.fetch(player.get())
                .thenAccept(found -> then.accept(found.orElse(null))), this.logger,
                "notify of punishment " + punishment.id());
    }

    private void send(final String permission, final Renderer renderer) {
        this.send(List.of(permission), renderer);
    }

    private void send(final List<String> permissions, final Renderer renderer) {
        final boolean censor = this.config.settings().display().censorIpAddresses();
        for (final OnlinePlayer player : this.platform.onlinePlayers()) {
            if (permissions.stream().allMatch(player::hasPermission)) {
                player.sendMessage(renderer.render(
                        player.locale().orElseGet(this.messages::defaultLocale),
                        !censor || player.hasPermission(Permissions.VIEW_IPS)));
            }
        }
        this.toConsole(renderer);
    }

    private void toConsole(final Renderer renderer) {
        final Audience console = this.platform.console();
        console.sendMessage(renderer.render(this.messages.defaultLocale(), true));
    }

    private TagResolver punishmentTags(final Punishment punishment,
            final @Nullable PlayerCounts counts, final Locale locale,
            final boolean showAddresses) {
        final Instant now = this.clock.instant();
        return TagResolver.resolver(this.placeholders.punishment(punishment, locale, now,
                this.names::name, showAddresses),
                this.placeholders.playerCounts(counts, true, now));
    }

    private void async(final Runnable task) {
        try {
            this.worker.execute(task);
        } catch (final RejectedExecutionException ignored) {
            // Shutting down: the notice is lost, which is fine.
        }
    }

}
