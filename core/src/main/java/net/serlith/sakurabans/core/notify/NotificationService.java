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
import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.player.AltEntry;
import net.serlith.sakurabans.api.template.LadderTemplate;
import net.serlith.sakurabans.api.template.TemplateInfo;
import net.serlith.sakurabans.core.configuration.ConfigService;
import net.serlith.sakurabans.core.configuration.settings.Settings;
import net.serlith.sakurabans.core.event.SakuraAltsJoinedEvent;
import net.serlith.sakurabans.core.event.SakuraEventBus;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.message.MessageService;
import net.serlith.sakurabans.core.message.Placeholders;
import net.serlith.sakurabans.core.model.ActorSources;
import net.serlith.sakurabans.core.model.LoginAttempt;
import net.serlith.sakurabans.core.model.PlayerCounts;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.platform.OnlinePlayer;
import net.serlith.sakurabans.core.platform.Platform;
import net.serlith.sakurabans.core.player.NameLookup;
import net.serlith.sakurabans.core.punish.PunishmentCounts;
import net.serlith.sakurabans.core.sync.SyncPacket;
import net.serlith.sakurabans.core.sync.SyncService;
import net.serlith.sakurabans.core.util.Futures;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Function;

public final class NotificationService {

    private static final Duration ALT_NOTICE_REPEAT = Duration.ofMinutes(30);
    /**
     * How long join notices about a just-banned player are held at least: the time for the
     * ban to reach the server the player is on and for the proxy to send them on.
     */
    static final Duration FALLBACK_WINDOW = Duration.ofSeconds(10);

    /** Where the action that is announced happened, as seen by the instance announcing it. */
    public enum Origin {
        /** Here: the local event bus. */
        THIS_INSTANCE,
        /** On another instance: a sync packet. */
        OTHER_INSTANCE
    }

    /**
     * Who already got the reply of the command behind an action, and so isn't sent its
     * notice: the player who ran it, or this instance's console.
     */
    private record Replied(@Nullable UUID player, boolean console) {

        private static final Replied NOBODY = new Replied(null, false);

        private static Replied to(final Operator operator, final String source,
                final Origin origin) {
            // Only commands reply. RCON's reply goes to the remote client, not to the console
            // this instance prints its notices on, and an API caller gets no reply at all.
            final UUID player = ActorSources.IN_GAME.equals(source)
                    && operator instanceof PlayerOperator issuer ? issuer.uuid() : null;
            final boolean console = origin == Origin.THIS_INSTANCE
                    && ActorSources.CONSOLE.equals(source);
            return player == null && !console ? NOBODY : new Replied(player, console);
        }

        private boolean got(final OnlinePlayer online) {
            return online.uuid().equals(this.player);
        }
    }

    private final Platform platform;
    private final MessageService messages;
    private final Placeholders placeholders;
    private final NameLookup names;
    private final ConfigService config;
    private final SakuraEventBus events;
    private final Throttle throttle;
    private final SyncService sync;
    private final Executor worker;
    private final InstantSource clock;
    private final PunishmentCounts counts;
    private final ComponentLogger logger;
    /** The definition a punishment came from, in memory (no database read). */
    private final Function<TemplateRef, Optional<TemplateInfo>> templates;
    private final List<Subscription> subscriptions = new ArrayList<>();

    public NotificationService(final Platform platform, final MessageService messages,
            final Placeholders placeholders, final NameLookup names, final ConfigService config,
            final SakuraEventBus events, final Throttle throttle, final SyncService sync,
            final Executor worker, final InstantSource clock, final PunishmentCounts counts,
            final ComponentLogger logger,
            final Function<TemplateRef, Optional<TemplateInfo>> templates) {
        this.platform = platform;
        this.messages = messages;
        this.placeholders = placeholders;
        this.names = names;
        this.config = config;
        this.events = events;
        this.throttle = throttle;
        this.sync = sync;
        this.worker = worker;
        this.clock = clock;
        this.counts = counts;
        this.logger = logger;
        this.templates = templates;
    }

    public void start() {
        this.subscriptions.add(this.events.subscribe(PunishmentCreatedEvent.class,
                EventPriority.MONITOR,
                event -> this.created(event.punishment(), event.visibility(),
                        Origin.THIS_INSTANCE)));
        this.subscriptions.add(this.events.subscribe(PunishmentRevokedEvent.class,
                EventPriority.MONITOR, event -> this.revoked(event.punishment(),
                        event.visibility(), Origin.THIS_INSTANCE)));
    }

    public void stop() {
        this.subscriptions.forEach(Subscription::unsubscribe);
        this.subscriptions.clear();
    }

    /**
     * {@code visibility}: how the command that made it is announced. An automatic ban of a
     * linked account isn't announced here: {@link #altsAutoBanned} tells of all of them once.
     */
    public void created(final Punishment punishment, final Visibility visibility,
            final Origin origin) {
        if (visibility == Visibility.QUIET || ActorSources.AUTO.equals(punishment.source())) {
            return;
        }
        final PunishmentType type = punishment.type();
        final boolean address = !(punishment.victim() instanceof PlayerVictim);
        final boolean temporary = !punishment.permanent();
        final MessageKey key = switch (type) {
            case BAN -> variant(address, temporary, MessageKey.NOTIFY_BAN,
                    MessageKey.NOTIFY_BAN_TEMPORARY, MessageKey.NOTIFY_BAN_IP,
                    MessageKey.NOTIFY_BAN_IP_TEMPORARY);
            case MUTE -> variant(address, temporary, MessageKey.NOTIFY_MUTE,
                    MessageKey.NOTIFY_MUTE_TEMPORARY, MessageKey.NOTIFY_MUTE_IP,
                    MessageKey.NOTIFY_MUTE_IP_TEMPORARY);
            case WARN -> MessageKey.NOTIFY_WARN;
            case KICK -> MessageKey.NOTIFY_KICK;
        };
        final MessageKey broadcast = switch (type) {
            case BAN -> variant(address, temporary, MessageKey.BROADCAST_BAN,
                    MessageKey.BROADCAST_BAN_TEMPORARY, MessageKey.BROADCAST_BAN_IP,
                    MessageKey.BROADCAST_BAN_IP_TEMPORARY);
            case MUTE -> variant(address, temporary, MessageKey.BROADCAST_MUTE,
                    MessageKey.BROADCAST_MUTE_TEMPORARY, MessageKey.BROADCAST_MUTE_IP,
                    MessageKey.BROADCAST_MUTE_IP_TEMPORARY);
            case WARN -> MessageKey.BROADCAST_WARN;
            case KICK -> MessageKey.BROADCAST_KICK;
        };
        // A shadow mute is never announced to players: they would learn of it.
        this.announce(punishment, key, punishment.shadow() ? null : broadcast,
                this.templateBroadcast(punishment).orElse(null), visibility,
                Replied.to(punishment.operator(), punishment.source(), origin), origin,
                locale -> TagResolver.empty());
    }

    /** The public line its template gives it: the step's, else the template's. */
    private Optional<String> templateBroadcast(final Punishment punishment) {
        return punishment.template().flatMap(ref -> this.templates.apply(ref)
                .flatMap(template -> {
                    final Optional<String> step = template instanceof LadderTemplate ladder
                            && ref.step().isPresent()
                            ? ladder.step(ref.step().getAsInt()).broadcast()
                            : Optional.empty();
                    return step.or(template::broadcast);
                }));
    }

    // Each variant is optional and reads as the plain text until a server defines it.
    private static MessageKey variant(final boolean address, final boolean temporary,
            final MessageKey plain, final MessageKey ofTemporary, final MessageKey ofAddress,
            final MessageKey ofTemporaryAddress) {
        if (address) {
            return temporary ? ofTemporaryAddress : ofAddress;
        }
        return temporary ? ofTemporary : plain;
    }

    /**
     * The one notice of the automatic bans that followed {@code ban}: to the staff who hear of
     * bans, whatever flag the first ban was given with (that announced its own command only).
     */
    public void altsAutoBanned(final Punishment ban, final List<String> names) {
        if (names.isEmpty()) {
            return;
        }
        // Nobody got a reply about these accounts: the operator is told too.
        this.prepared(ban, MessageKey.NOTIFY_ALTS_AUTO_BANNED, counts -> {
            final Renderer renderer = (locale, showAddresses, viewer) -> this.messages.render(
                    MessageKey.NOTIFY_ALTS_AUTO_BANNED, locale, viewer,
                    this.punishmentTags(ban, counts, locale, showAddresses),
                    Placeholder.unparsed("count", Integer.toString(names.size())),
                    Placeholder.unparsed("names", String.join(", ", names)));
            this.async(() -> this.send(Visibility.NORMAL, PunishmentType.BAN, Replied.NOBODY,
                    renderer, null));
        });
    }

    /** The notice of automatic bans made on another instance. */
    public void altsAutoBannedReceived(final Punishment ban, final List<String> names) {
        if (this.networked()) {
            this.altsAutoBanned(ban, names);
        }
    }

    public void revoked(final Punishment punishment, final Visibility visibility,
            final Origin origin) {
        if (visibility == Visibility.QUIET) {
            return;
        }
        final MessageKey key = switch (punishment.type()) {
            case BAN -> MessageKey.NOTIFY_UNBAN;
            case MUTE -> MessageKey.NOTIFY_UNMUTE;
            case WARN -> MessageKey.NOTIFY_UNWARN;
            case KICK -> throw new IllegalArgumentException("a kick can't be revoked");
        };
        final Replied replied = punishment.end().flatMap(PunishmentEnd::actor)
                .map(revoker -> Replied.to(revoker.operator(), revoker.source(), origin))
                .orElse(Replied.NOBODY);
        final MessageKey broadcast = switch (punishment.type()) {
            case BAN -> MessageKey.BROADCAST_UNBAN;
            case MUTE -> MessageKey.BROADCAST_UNMUTE;
            case WARN -> MessageKey.BROADCAST_UNWARN;
            case KICK -> throw new IllegalArgumentException("a kick can't be revoked");
        };
        this.announce(punishment, key, punishment.shadow() ? null : broadcast, null, visibility,
                replied, origin, locale -> this.placeholders
                .revokeReasonSuffix(punishment, MessageKey.NOTIFY_REVOKE_REASON_SUFFIX, locale));
    }

    /**
     * A banned player was refused here: staff and the console are told, here and, through a
     * packet, on every other instance, however the ban was announced. Not while throttled or
     * held.
     */
    public void attemptedJoin(final LoginAttempt attempt, final Punishment ban,
            final @Nullable String country) {
        if (!this.joinNoticeDue(attempt.uuid(), attempt.address())) {
            return;
        }
        this.showJoinAttempt(ban, attempt.name(), country);
        this.publish(new SyncPacket.JoinAttemptPacket(ban.id(), attempt.uuid(),
                attempt.name(), country));
    }

    public void joinAttemptReceived(final SyncPacket.JoinAttemptPacket packet,
            final Punishment ban) {
        if (this.networked()) {
            this.showJoinAttempt(ban, packet.name(), packet.country().orElse(null));
        }
    }

    private void showJoinAttempt(final Punishment ban, final String name,
            final @Nullable String country) {
        this.prepared(ban, MessageKey.NOTIFY_ATTEMPT_JOIN, counts -> this.async(() ->
                this.send(Permissions.NOTIFY_ATTEMPT_JOIN, (locale, showAddresses, viewer) ->
                        this.messages.render(MessageKey.NOTIFY_ATTEMPT_JOIN, locale, viewer,
                                this.punishmentTags(ban, counts, locale, showAddresses),
                                Placeholder.unparsed("name", name),
                                Placeholders.country(country)))));
    }

    /** {@code country} null: not known. */
    public void attemptedGeoIp(final LoginAttempt attempt, final @Nullable String country) {
        if (!this.joinNoticeDue(attempt.uuid(), attempt.address())) {
            return;
        }
        this.showGeoIp(attempt.name(), country);
        this.publish(new SyncPacket.GeoIpAttemptPacket(attempt.uuid(), attempt.name(),
                country));
    }

    public void geoIpAttemptReceived(final SyncPacket.GeoIpAttemptPacket packet) {
        if (this.networked()) {
            this.showGeoIp(packet.name(), packet.country().orElse(null));
        }
    }

    private void showGeoIp(final String name, final @Nullable String country) {
        this.async(() -> this.send(Permissions.NOTIFY_ATTEMPT_JOIN,
                (locale, showAddresses, viewer) -> this.messages.render(MessageKey.NOTIFY_ATTEMPT_GEOIP, locale, viewer,
                        Placeholder.unparsed("name", name), Placeholders.country(country != null
                                ? country
                                : this.messages.renderPlain(MessageKey.GEOIP_UNKNOWN_COUNTRY,
                                        locale)))));
    }

    // The attempt and alt notices of this server stay here when the setting says so.
    private void publish(final SyncPacket.StaffNoticePacket packet) {
        if (this.networked()) {
            this.sync.publish(packet);
        }
    }

    private boolean networked() {
        return this.config.settings().notifications().networkStaffNotices();
    }

    private boolean joinNoticeDue(final UUID uuid, final InetAddress address) {
        return !this.throttle.held(addressKey(address))
                && this.throttle.tryAcquire(joinKey(uuid),
                        this.config.settings().notifications().attemptThrottle());
    }

    private static String joinKey(final UUID uuid) {
        return "join:" + uuid;
    }

    private static String addressKey(final InetAddress address) {
        return "join-address:" + address.getHostAddress();
    }

    /**
     * A ban was enforced here (issued here, or received from another instance), so its
     * players may be sent to another server by a proxy, which then refuses them: those
     * refusals are no attempts of the player's, and aren't announced for a while. A real
     * attempt in that window isn't either. {@code players}: the online players it reached.
     */
    public void banEnforced(final Punishment ban, final Collection<UUID> players) {
        final Duration throttle = this.config.settings().notifications().attemptThrottle();
        final Duration window = throttle.compareTo(FALLBACK_WINDOW) > 0
                ? throttle : FALLBACK_WINDOW;
        switch (ban.victim()) {
            case PlayerVictim player -> this.throttle.hold(joinKey(player.uuid()), window);
            case AddressVictim address ->
                    this.throttle.hold(addressKey(address.address()), window);
            case CompositeVictim composite -> {
                this.throttle.hold(joinKey(composite.uuid()), window);
                this.throttle.hold(addressKey(composite.address()), window);
            }
            // A range names nobody: only the players it reached here.
            case AddressRangeVictim range -> {}
        }
        players.forEach(uuid -> this.throttle.hold(joinKey(uuid), window));
    }

    /**
     * {@code visible}: the alts staff without {@code alts.viewhidden} hear of, null when they
     * hear nothing; both lists are cut to {@code limit} here and sent so to other instances.
     */
    public void joinedWithAlts(final UUID uuid, final String name, final List<AltEntry> alts,
            final @Nullable List<AltEntry> visible, final int limit,
            final @Nullable String country) {
        if (!this.throttle.tryAcquire("alts:" + uuid, ALT_NOTICE_REPEAT)) {
            return;
        }
        final SyncPacket.AltsJoinPacket packet = new SyncPacket.AltsJoinPacket(uuid, name,
                shown(alts, limit), visible == null ? null : shown(visible, limit), country);
        this.showAlts(packet);
        this.publish(packet);
        // The webhook gets every alt, hidden ones included, from this server only.
        this.events.post(new SakuraAltsJoinedEvent(uuid, name, packet.all().shown().stream()
                .map(SyncPacket.AltsJoinPacket.Alt::name).toList(), packet.all().count()));
    }

    private static SyncPacket.AltsJoinPacket.Alts shown(final List<AltEntry> alts,
            final int limit) {
        return new SyncPacket.AltsJoinPacket.Alts(alts.size(), alts.stream()
                .limit(Math.max(0, limit))
                .map(alt -> new SyncPacket.AltsJoinPacket.Alt(alt.account().name(),
                        !alt.activePunishments().isEmpty()))
                .toList());
    }

    public void altsJoinReceived(final SyncPacket.AltsJoinPacket packet) {
        if (this.networked()) {
            this.showAlts(packet);
        }
    }

    private void showAlts(final SyncPacket.AltsJoinPacket packet) {
        this.async(() -> {
            final String country = packet.country().orElse(null);
            final Renderer all = this.altsNotice(packet.name(), packet.all(), country);
            final Renderer shown = packet.visible()
                    .map(visible -> this.altsNotice(packet.name(), visible, country))
                    .orElse(null);
            final boolean censor = this.config.settings().display().censorIpAddresses();
            for (final OnlinePlayer player : this.platform.onlinePlayers()) {
                if (!player.hasPermission(Permissions.ALTS_NOTIFY)) {
                    continue;
                }
                final Renderer renderer = player.hasPermission(Permissions.ALTS_VIEW_HIDDEN)
                        ? all : shown;
                if (renderer != null) {
                    MessageService.deliver(player, renderer.render(
                            player.locale().orElseGet(this.messages::defaultLocale),
                            !censor || player.hasPermission(Permissions.VIEW_IPS),
                            viewer(player)));
                }
            }
            this.toConsole(all);
        });
    }

    private Renderer altsNotice(final String name, final SyncPacket.AltsJoinPacket.Alts alts,
            final @Nullable String country) {
        return (locale, showAddresses, viewer) -> {
            final List<Component> names = new ArrayList<>();
            for (final SyncPacket.AltsJoinPacket.Alt alt : alts.shown()) {
                names.add(this.messages.render(alt.punished()
                                ? MessageKey.NOTIFY_ALTS_PUNISHED_NAME
                                : MessageKey.NOTIFY_ALTS_NAME, locale,
                        Placeholder.unparsed("name", alt.name())));
            }
            return this.messages.render(MessageKey.NOTIFY_ALTS_JOIN, locale, viewer,
                    Placeholder.unparsed("name", name),
                    Placeholder.unparsed("count", Integer.toString(alts.count())),
                    Placeholder.component("alts", Component.join(JoinConfiguration.commas(true),
                            names)),
                    Placeholders.country(country));
        };
    }

    /** However the mute was announced; not while throttled. */
    public void attemptedChat(final OnlinePlayer player, final Punishment mute,
            final String message) {
        if (!this.throttle.tryAcquire("chat:" + player.uuid(),
                this.config.settings().notifications().attemptThrottle())) {
            return;
        }
        final SyncPacket.ChatAttemptPacket packet = new SyncPacket.ChatAttemptPacket(mute.id(),
                player.uuid(), player.name(), message);
        this.async(() -> this.showChat(mute, player.name(), message,
                this.counts.cached(player.uuid()).orElse(null)));
        this.publish(packet);
    }

    public void chatAttemptReceived(final SyncPacket.ChatAttemptPacket packet,
            final Punishment mute) {
        if (!this.networked()) {
            return;
        }
        this.prepared(mute, MessageKey.NOTIFY_ATTEMPT_CHAT, counts -> this.async(() ->
                this.showChat(mute, packet.name(), packet.message(), counts)));
    }

    private void showChat(final Punishment mute, final String name, final String message,
            final @Nullable PlayerCounts counts) {
        this.send(Permissions.NOTIFY_ATTEMPT_CHAT, (locale, showAddresses, viewer) ->
                this.messages.render(MessageKey.NOTIFY_ATTEMPT_CHAT, locale, viewer,
                        this.punishmentTags(mute, counts, locale, showAddresses),
                        Placeholder.unparsed("name", name),
                        Placeholder.unparsed("message", message)));
    }

    @FunctionalInterface
    private interface Renderer {
        /** {@code viewer}: the tags that depend on who reads it. */
        Component render(Locale locale, boolean showAddresses, TagResolver viewer);
    }

    /**
     * {@code broadcastKey}: the public line, or null when players are never told.
     * {@code broadcastText}: the text its template has for that line, or null for the key's.
     */
    private void announce(final Punishment punishment, final MessageKey key,
            final @Nullable MessageKey broadcastKey, final @Nullable String broadcastText,
            final Visibility visibility,
            final Replied replied, final Origin origin,
            final Function<Locale, TagResolver> extra) {
        // What another server issued is told here only as far as the settings say.
        final Settings.Notifications settings = this.config.settings().notifications();
        final boolean staff = origin == Origin.THIS_INSTANCE || settings.networkStaffNotices();
        final boolean players = origin == Origin.THIS_INSTANCE || settings.networkBroadcasts();
        if (!staff && !players) {
            return;
        }
        this.prepared(punishment, key, counts -> {
            final Renderer renderer = (locale, showAddresses, viewer) -> this.messages.render(key,
                    locale, viewer, this.punishmentTags(punishment, counts, locale, showAddresses),
                    this.visibilityTag(visibility, locale), extra.apply(locale));
            // Never any part of an address, whoever reads it. A later resolver wins.
            final Renderer broadcast = broadcastKey == null || !players ? null
                    : (locale, showAddresses, viewer) -> {
                        final TagResolver tags = TagResolver.resolver(viewer,
                                this.punishmentTags(punishment, counts, locale, false),
                                extra.apply(locale),
                                Placeholder.unparsed("victim", this.placeholders.publicVictim(
                                        punishment.victim(), this.names::cached)),
                                this.displayNames() ? this.placeholders.publicDisplayNames(
                                        punishment, this::displayName) : TagResolver.empty());
                        return broadcastText == null
                                ? this.messages.render(broadcastKey, locale, tags)
                                : this.messages.renderText(broadcastText, locale, tags);
                    };
            this.send(visibility, punishment.type(), replied, staff ? renderer : null, broadcast);
        });
    }

    private TagResolver visibilityTag(final Visibility visibility, final Locale locale) {
        return Placeholder.component("silent", switch (visibility) {
            case NORMAL -> Component.empty();
            case SILENT -> this.messages.render(MessageKey.NOTIFY_SILENT_TAG, locale);
            case HIDDEN, QUIET -> this.messages.render(MessageKey.NOTIFY_HIDDEN_TAG, locale);
        });
    }

    /**
     * Then: the victim's name in the cache (read from the database on a miss, so another
     * server shows a name, not a UUID), and its counts when the text uses them. Without a miss
     * {@code then} runs at once, on this thread.
     */
    private void prepared(final Punishment punishment, final MessageKey key,
            final Consumer<@Nullable PlayerCounts> then) {
        final List<UUID> named = Placeholders.countedPlayer(punishment).stream().toList();
        final CompletableFuture<Void> ready = this.names.warm(named).exceptionally(failure -> {
            this.logger.warn("Could not read the name of {}; its UUID is shown", named, failure);
            return null;
        });
        Futures.logged(ready.thenRun(() -> this.withCounts(punishment, key, then)), this.logger,
                "notify of punishment " + punishment.id());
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

    /**
     * Whether players are told of an action of this visibility and type with its public line,
     * here: a normal one whose type is listed in {@code notifications.public}, whatever its
     * scope. The victim's own "lifted" line follows this too, so they are told once.
     */
    public boolean announcedPublicly(final Visibility visibility, final PunishmentType type) {
        return visibility == Visibility.NORMAL
                && this.config.settings().notifications().publicTypes().contains(type);
    }

    /**
     * Normal: the notify holders, and everybody else with {@code broadcast} when it is
     * {@link #announcedPublicly announced publicly}; silent: the silent ones; hidden: the
     * console only.
     */
    private void send(final Visibility visibility, final PunishmentType type,
            final Replied replied, final @Nullable Renderer renderer,
            final @Nullable Renderer broadcast) {
        final String permission = switch (visibility) {
            case NORMAL -> Permissions.notify(type);
            case SILENT -> Permissions.notifySilent(type);
            case HIDDEN, QUIET -> null;
        };
        if (permission != null) {
            final boolean censor = this.config.settings().display().censorIpAddresses();
            final boolean tellPlayers = broadcast != null
                    && this.announcedPublicly(visibility, type);
            for (final OnlinePlayer player : this.platform.onlinePlayers()) {
                if (replied.got(player)) {
                    continue;
                }
                final Locale locale = player.locale().orElseGet(this.messages::defaultLocale);
                if (renderer != null && player.hasPermission(permission)) {
                    MessageService.deliver(player, renderer.render(locale,
                            !censor || player.hasPermission(Permissions.VIEW_IPS),
                            viewer(player)));
                } else if (tellPlayers) {
                    MessageService.deliver(player, broadcast.render(locale, false,
                            viewer(player)));
                }
            }
        }
        if (renderer != null && !replied.console()) {
            this.toConsole(renderer);
        }
    }

    private void send(final String permission, final Renderer renderer) {
        final boolean censor = this.config.settings().display().censorIpAddresses();
        for (final OnlinePlayer player : this.platform.onlinePlayers()) {
            if (player.hasPermission(permission)) {
                MessageService.deliver(player, renderer.render(
                        player.locale().orElseGet(this.messages::defaultLocale),
                        !censor || player.hasPermission(Permissions.VIEW_IPS),
                        viewer(player)));
            }
        }
        this.toConsole(renderer);
    }

    private void toConsole(final Renderer renderer) {
        final Audience console = this.platform.console();
        MessageService.deliver(console, renderer.render(this.messages.defaultLocale(), true,
                MessageService.staffHover(true)));
    }

    private static TagResolver viewer(final OnlinePlayer player) {
        return MessageService.staffHover(player.hasPermission(Permissions.HOVER));
    }

    private TagResolver punishmentTags(final Punishment punishment,
            final @Nullable PlayerCounts counts, final Locale locale,
            final boolean showAddresses) {
        final Instant now = this.clock.instant();
        return TagResolver.resolver(this.placeholders.punishment(punishment, locale, now,
                this.names::cached, showAddresses),
                this.placeholders.playerCounts(counts, true, now),
                this.displayNames() ? this.placeholders.displayNames(punishment,
                        this::displayName, showAddresses) : TagResolver.empty());
    }

    private boolean displayNames() {
        return this.config.settings().display().useDisplayNames();
    }

    // Only of a player who is on this server: another instance shows the name.
    private Optional<Component> displayName(final UUID uuid) {
        return this.platform.player(uuid).map(OnlinePlayer::displayName);
    }

    private void async(final Runnable task) {
        try {
            this.worker.execute(task);
        } catch (final RejectedExecutionException ignored) {
            // Shutting down: the notice is lost, which is fine.
        }
    }

}
