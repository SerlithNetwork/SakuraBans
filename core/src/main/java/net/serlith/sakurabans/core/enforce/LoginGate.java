package net.serlith.sakurabans.core.enforce;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.serlith.sakurabans.api.event.PlayerDenyEvent.Denial;
import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.player.AltEntry;
import net.serlith.sakurabans.core.alts.AltService;
import net.serlith.sakurabans.core.alts.SakuraAllowListService;
import net.serlith.sakurabans.core.concurrent.Lifecycle;
import net.serlith.sakurabans.core.configuration.ConfigService;
import net.serlith.sakurabans.core.configuration.settings.Settings;
import net.serlith.sakurabans.core.event.SakuraEventBus;
import net.serlith.sakurabans.core.event.SakuraPlayerDenyEvent;
import net.serlith.sakurabans.core.geoip.Country;
import net.serlith.sakurabans.core.geoip.CountryLookup;
import net.serlith.sakurabans.core.model.LoginAttempt;
import net.serlith.sakurabans.core.notify.NotificationService;
import net.serlith.sakurabans.core.permission.PermissionService;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.player.NameCache;
import net.serlith.sakurabans.core.player.OnlinePresence;
import net.serlith.sakurabans.core.punish.ActiveRangeCache;
import net.serlith.sakurabans.core.punish.Applicabilities;
import net.serlith.sakurabans.core.punish.MuteCache;
import net.serlith.sakurabans.core.punish.PunishmentCounts;
import net.serlith.sakurabans.core.scope.SakuraScopeService;
import net.serlith.sakurabans.core.storage.repository.PlayerRepository;
import net.serlith.sakurabans.core.storage.repository.PunishmentRepository;
import net.serlith.sakurabans.core.util.Futures;
import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

public final class LoginGate {

    private final Lifecycle lifecycle;
    private final ConfigService config;
    private final SakuraScopeService scopes;
    private final PunishmentRepository punishments;
    private final PlayerRepository players;
    private final NameCache names;
    private final MuteCache mutes;
    private final EnforcementMessages messages;
    private final NotificationService notifications;
    private final SakuraEventBus events;
    private final InstantSource clock;
    private final AltService alts;
    private final ActiveRangeCache ranges;
    private final LocalEnforcer enforcer;
    private final LockdownService lockdowns;
    private final AltAutoBans autoBans;
    private final PunishmentCounts counts;
    private final CountryLookup countries;
    private final SakuraAllowListService allowList;
    private final PermissionService permissions;
    private final OnlinePresence presence;
    private final ComponentLogger logger;
    // The bans the login check found and still let the player in with (login-check: false, a
    // listed server, a cancelled deny event): the join's second look leaves those alone.
    private final Map<UUID, Set<Long>> admittedBans = new ConcurrentHashMap<>();

    public LoginGate(final Lifecycle lifecycle, final ConfigService config,
            final SakuraScopeService scopes, final PunishmentRepository punishments,
            final PlayerRepository players, final NameCache names, final MuteCache mutes,
            final EnforcementMessages messages, final NotificationService notifications,
            final SakuraEventBus events, final InstantSource clock, final AltService alts,
            final ActiveRangeCache ranges, final LocalEnforcer enforcer,
            final LockdownService lockdowns,
            final AltAutoBans autoBans, final PunishmentCounts counts,
            final CountryLookup countries, final SakuraAllowListService allowList,
            final PermissionService permissions, final OnlinePresence presence,
            final ComponentLogger logger) {
        this.lifecycle = lifecycle;
        this.config = config;
        this.scopes = scopes;
        this.punishments = punishments;
        this.players = players;
        this.names = names;
        this.mutes = mutes;
        this.messages = messages;
        this.notifications = notifications;
        this.events = events;
        this.clock = clock;
        this.alts = alts;
        this.ranges = ranges;
        this.enforcer = enforcer;
        this.lockdowns = lockdowns;
        this.autoBans = autoBans;
        this.counts = counts;
        this.countries = countries;
        this.allowList = allowList;
        this.permissions = permissions;
        this.presence = presence;
        this.logger = logger;
    }

    public CompletableFuture<LoginDecision> check(final LoginAttempt attempt) {
        if (!this.lifecycle.running()) {
            return CompletableFuture.completedFuture(this.unchecked(attempt,
                    Denial.LOGIN_CHECK_FAILED));
        }
        final Settings settings = this.config.settings();
        final AtomicReference<CompletableFuture<?>> recorded =
                new AtomicReference<>(CompletableFuture.completedFuture(null));
        this.names.put(attempt.uuid(), attempt.name());
        this.admittedBans.remove(attempt.uuid());
        Futures.logged(this.mutes.load(attempt.uuid(), attempt.address()), this.logger,
                "load the mutes of " + attempt.name());
        Futures.logged(this.counts.load(attempt.uuid()), this.logger,
                "count the punishments of " + attempt.name());
        return this.bounded(attempt, Denial.LOGIN_CHECK_FAILED, this.locked(attempt,
                        this.scopes.localScopes(), Denial.LOGIN_LOCKDOWN)
                .thenCompose(locked -> {
                    if (locked.isPresent()) {
                        return CompletableFuture.completedFuture(locked.get());
                    }
                    // A proxy records the address when the player reaches a server.
                    recorded.set(this.record(attempt, settings, !this.scopes.proxy()));
                    return this.bans(attempt, settings, this.scopes.localScopes())
                            .thenApply(bans -> {
                                final LoginDecision decision = this.admitted(bans, settings)
                                        .orElseGet(() -> this.decide(attempt, bans,
                                                Denial.LOGIN_BANNED, null, true));
                                if (decision instanceof LoginDecision.Denied) {
                                    this.autoBans.joined(attempt, bans);
                                } else if (!bans.isEmpty()) {
                                    this.admittedBans.put(attempt.uuid(), bans.stream()
                                            .map(Punishment::id)
                                            .collect(Collectors.toUnmodifiableSet()));
                                }
                                return decision;
                            })
                            .thenCompose(decision -> this.geoip(attempt, decision));
                }))
                .whenComplete((decision, ignored) -> {
                    if (decision instanceof LoginDecision.Denied) {
                        this.admittedBans.remove(attempt.uuid());
                        this.mutes.invalidate(attempt.uuid());
                        this.counts.forget(attempt.uuid());
                    } else if (decision != null) {
                        recorded.get().whenComplete((done, failure) ->
                                this.noticeAlts(attempt));
                    }
                });
    }

    // A proxy with servers that let banned players in admits them (the server checks keep
    // them there); a backend with login-check: false admits them. Told once they are in; staff
    // hear nothing, since nothing was refused.
    private Optional<LoginDecision> admitted(final List<Punishment> bans,
            final Settings settings) {
        if (bans.isEmpty()) {
            return Optional.empty();
        }
        final Settings.Enforcement enforcement = settings.enforcement();
        final boolean admits = this.scopes.proxy()
                ? !enforcement.serversWithoutLoginCheck().isEmpty()
                : !enforcement.loginCheck();
        if (!admits) {
            return Optional.empty();
        }
        return Optional.of(new LoginDecision.Allowed(this.messages.bannedAdmitted(bans.getFirst(),
                this.messages.defaultLocale())));
    }

    /**
     * The country lists, for a login the ban check let through (an admitted banned player
     * too: GeoIP is not a ban). Only here, at login; a proxy's server switch doesn't check it.
     * Off, or with both lists empty, nothing is looked up and nothing changes.
     */
    private CompletableFuture<LoginDecision> geoip(final LoginAttempt attempt,
            final LoginDecision decision) {
        final Settings.GeoIp geoip = this.config.settings().geoip();
        if (!(decision instanceof LoginDecision.Allowed)
                || geoip.blacklist().isEmpty() && geoip.whitelist().isEmpty()
                || this.countries.state() == CountryLookup.State.DISABLED
                || this.allowList.isAllowed(attempt.uuid())
                || this.allowList.isAllowed(attempt.address())) {
            return CompletableFuture.completedFuture(decision);
        }
        final Country country = this.countries.country(attempt.address()).orElse(null);
        if (!blocked(geoip, country)) {
            return CompletableFuture.completedFuture(decision);
        }
        // Asked only of those the lists turn away. Not online yet: the bypass comes from
        // LuckPerms, as the lockdown's does; without it, nobody has it at login.
        return this.permissions.has(attempt.uuid(), Permissions.GEOIP_BYPASS)
                .thenApply(bypass -> bypass.orElse(false) ? decision
                        : this.geoipDenied(attempt, country, decision));
    }

    /** {@code country} null: unknown. A non-empty whitelist wins over the blacklist. */
    static boolean blocked(final Settings.GeoIp geoip, final @Nullable Country country) {
        if (country == null) {
            return !geoip.allowUnknown();
        }
        if (!geoip.whitelist().isEmpty()) {
            return !geoip.whitelist().contains(country.code());
        }
        return geoip.blacklist().contains(country.code());
    }

    // Not a punishment: nothing is stored or audited, and no webhook is posted.
    private LoginDecision geoipDenied(final LoginAttempt attempt, final @Nullable Country country,
            final LoginDecision allowed) {
        final SakuraPlayerDenyEvent event = this.events.post(new SakuraPlayerDenyEvent(
                attempt.uuid(), attempt.name(), attempt.address(), Denial.LOGIN_GEOIP_BLOCKED,
                null, this.messages.geoipScreen(country, this.messages.defaultLocale())));
        if (event.cancelled()) {
            return allowed;
        }
        this.notifications.attemptedGeoIp(attempt, country == null ? null : country.name());
        return new LoginDecision.Denied(event.message(), Denial.LOGIN_GEOIP_BLOCKED, null);
    }

    private CompletableFuture<Optional<LoginDecision>> locked(final LoginAttempt attempt,
            final Set<? extends Scope> scopes, final Denial denial) {
        return this.lockdowns.blocking(attempt.uuid(), scopes)
                .thenApply(lockdown -> lockdown.map(found -> this.denied(attempt, denial,
                        this.messages.lockdownScreen(found, this.messages.defaultLocale()))));
    }

    private void noticeAlts(final LoginAttempt attempt) {
        final Settings settings = this.config.settings();
        final Settings.JoinNotification join = settings.alts().joinNotification();
        if (!join.enabled()) {
            return;
        }
        Futures.logged(this.alts.alts(attempt.uuid(), settings.enforcement().addressStrictness())
                .thenAccept(found -> {
                    if (!notable(found, join)) {
                        return;
                    }
                    // Staff without viewhidden hear only of visible alts, and nothing
                    // when the joining player is hidden.
                    final Settings.HiddenPlayers hidden = settings.alts().hiddenPlayers();
                    final List<AltEntry> visible = hidden.hidesPlayer(attempt.uuid(),
                            attempt.name()) || hidden.hidesAddress(attempt.address())
                            ? List.of()
                            : AltService.visible(found, hidden);
                    this.notifications.joinedWithAlts(attempt.uuid(), attempt.name(), found,
                            notable(visible, join) ? visible : null, join.limit(),
                            this.countries.countryName(attempt.address()).orElse(null));
                }), this.logger, "look up the alts of " + attempt.name());
    }

    private static boolean notable(final List<AltEntry> alts,
            final Settings.JoinNotification join) {
        return alts.size() >= join.threshold()
                && (!join.onlyIfPunished() || AltService.anyPunished(alts));
    }

    public void connected(final LoginAttempt attempt) {
        if (this.lifecycle.running()) {
            this.record(attempt, this.config.settings(), true);
        }
    }

    public CompletableFuture<LoginDecision> checkServer(final LoginAttempt attempt,
            final String server) {
        return this.checkServer(attempt, server, false);
    }

    /**
     * A proxy's check before a player connects to {@code server}. {@code initial}: the first
     * server after the login; a banned player let in is sent on to a server without a
     * login check then, and staff aren't told of it. A non-empty
     * {@code servers-without-login-check} checks every connection, whatever
     * {@code enforce-server-switch} says, since it is what keeps banned players there.
     */
    public CompletableFuture<LoginDecision> checkServer(final LoginAttempt attempt,
            final String server, final boolean initial) {
        final Settings settings = this.config.settings();
        final Settings.Enforcement enforcement = settings.enforcement();
        final boolean listed = !enforcement.serversWithoutLoginCheck().isEmpty();
        if (!enforcement.enforceServerSwitch() && !listed) {
            return CompletableFuture.completedFuture(new LoginDecision.Allowed());
        }
        if (!this.lifecycle.running()) {
            return CompletableFuture.completedFuture(this.unchecked(attempt,
                    Denial.SERVER_SWITCH_CHECK_FAILED));
        }
        if (enforcement.withoutLoginCheck(server)) {
            // Lockdowns still close it; bans don't.
            return this.bounded(attempt, Denial.SERVER_SWITCH_CHECK_FAILED,
                    this.locked(attempt, this.scopes.scopesOn(server),
                                    Denial.SERVER_SWITCH_LOCKDOWN)
                            .thenApply(locked -> locked.orElseGet(LoginDecision.Allowed::new)));
        }
        // Servers without a login check first, in their order, then the proxy's own.
        final List<String> fallbacks = new ArrayList<>();
        for (final String candidate : enforcement.serversWithoutLoginCheck()) {
            if (!candidate.equalsIgnoreCase(server)) {
                fallbacks.add(candidate);
            }
        }
        this.scopes.fallbackServers().stream()
                .filter(fallback -> !fallback.equalsIgnoreCase(server))
                .filter(fallback -> fallbacks.stream().noneMatch(fallback::equalsIgnoreCase))
                .forEach(fallbacks::add);
        final Set<Scope> scopes = new HashSet<>(this.scopes.scopesOn(server));
        fallbacks.forEach(fallback -> scopes.addAll(this.scopes.scopesOn(fallback)));
        return this.bounded(attempt, Denial.SERVER_SWITCH_CHECK_FAILED,
                this.locked(attempt, this.scopes.scopesOn(server), Denial.SERVER_SWITCH_LOCKDOWN)
                .thenCompose(locked -> locked.isPresent()
                        ? CompletableFuture.completedFuture(locked.get())
                        : this.bans(attempt, settings, scopes)
                .thenApply(bans -> {
                    final List<Punishment> here = this.on(server, bans);
                    final String fallback = fallbacks.stream()
                            .filter(candidate -> enforcement.withoutLoginCheck(candidate)
                                    || this.on(candidate, bans).isEmpty())
                            .findFirst()
                            .orElse(null);
                    // A banned player let in at login is on the way to a server that takes
                    // them: nothing was refused that staff need to hear of.
                    final boolean notify = !(initial && listed && fallback != null
                            && enforcement.withoutLoginCheck(fallback));
                    return this.decide(attempt, here, Denial.SERVER_SWITCH_BANNED, fallback,
                            notify);
                })));
    }

    private CompletableFuture<List<Punishment>> bans(final LoginAttempt attempt,
            final Settings settings, final Set<Scope> scopes) {
        final AddressStrictness strictness = settings.enforcement().addressStrictness();
        final Instant now = this.clock.instant();
        return this.punishments.activeApplicable(PunishmentType.BAN,
                        Applicabilities.of(attempt.uuid(), attempt.address(), strictness),
                        scopes, now)
                .thenCompose(found -> this.restored(found, attempt))
                .thenCompose(found -> this.ranges.matching(PunishmentType.BAN, attempt.uuid(),
                                attempt.address(), strictness, scopes, now)
                        .thenApply(ranged -> {
                            final List<Punishment> all = new ArrayList<>(found);
                            all.addAll(ranged);
                            return List.copyOf(all);
                        }));
    }

    private CompletableFuture<List<Punishment>> restored(final List<Punishment> bans,
            final LoginAttempt attempt) {
        return this.punishments.restoreErased(bans, attempt.uuid(), attempt.address(),
                        this.clock.instant())
                .thenApply(restored -> {
                    if (restored.isEmpty()) {
                        return bans;
                    }
                    Futures.logged(this.mutes.reloadAll(), this.logger,
                            "reload mutes after restoring an erased address");
                    return restored.get();
                });
    }

    private List<Punishment> on(final String server, final List<Punishment> bans) {
        final Set<Scope> scopes = this.scopes.scopesOn(server);
        return bans.stream().filter(ban -> scopes.contains(ban.scope())).toList();
    }

    /**
     * The player is listed as online now. A ban issued between their login check and this
     * moment found nobody to disconnect, so the bans are looked up once more (off the calling
     * thread) and enforced as for an online player.
     */
    public void joined(final UUID uuid) {
        this.presence.joined(uuid);
        if (!this.lifecycle.running()) {
            return;
        }
        this.enforcer.joined(uuid);
        final Settings settings = this.config.settings();
        final Settings.Enforcement enforcement = settings.enforcement();
        final Set<Long> admitted = this.admittedBans.remove(uuid);
        // A proxy that checks server connections looked again when the player, listed by
        // then, connected to this first server.
        if (this.scopes.proxy() && (enforcement.enforceServerSwitch()
                || !enforcement.serversWithoutLoginCheck().isEmpty())) {
            return;
        }
        // Only what the login check did not see: what it saw and let through stays decided.
        this.enforcer.joinedBanned(uuid, player -> this.bans(new LoginAttempt(player.uuid(),
                player.name(), player.address(), player.currentServer().orElse(null)), settings,
                this.scopes.localScopes())
                .thenApply(bans -> admitted == null ? bans : bans.stream()
                        .filter(ban -> !admitted.contains(ban.id()))
                        .toList()));
    }

    public void quit(final UUID uuid) {
        this.presence.quit(uuid);
        this.admittedBans.remove(uuid);
        this.mutes.invalidate(uuid);
        this.counts.forget(uuid);
    }

    private CompletableFuture<LoginDecision> bounded(final LoginAttempt attempt,
            final Denial denial, final CompletableFuture<LoginDecision> decision) {
        final Duration timeout = this.config.settings().enforcement().loginCheckTimeout();
        return decision
                .orTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS)
                .exceptionally(failure -> {
                    final Throwable cause = Futures.unwrap(failure);
                    if (cause instanceof TimeoutException) {
                        this.logger.warn("The ban check of {} took longer than {} ms;"
                                + " turning them away", attempt.name(), timeout.toMillis());
                    } else {
                        this.logger.error("The ban check of {} failed; turning them away",
                                attempt.name(), cause);
                    }
                    return this.unchecked(attempt, denial);
                });
    }

    private LoginDecision unchecked(final LoginAttempt attempt, final Denial denial) {
        return this.denied(attempt, denial,
                this.messages.checkFailed(this.messages.defaultLocale()));
    }

    private LoginDecision denied(final LoginAttempt attempt, final Denial denial,
            final Component screen) {
        final SakuraPlayerDenyEvent event = this.events.post(new SakuraPlayerDenyEvent(
                attempt.uuid(), attempt.name(), attempt.address(), denial, null, screen));
        if (event.cancelled()) {
            return new LoginDecision.Allowed();
        }
        return new LoginDecision.Denied(event.message(), denial, null);
    }

    private LoginDecision decide(final LoginAttempt attempt, final List<Punishment> bans,
            final Denial denial, final @Nullable String fallback, final boolean notify) {
        if (bans.isEmpty()) {
            return new LoginDecision.Allowed();
        }
        final Punishment ban = bans.getFirst();
        final SakuraPlayerDenyEvent event = this.events.post(new SakuraPlayerDenyEvent(
                attempt.uuid(), attempt.name(), attempt.address(), denial, ban,
                this.messages.banScreen(ban, attempt.uuid(), this.messages.defaultLocale())));
        if (event.cancelled()) {
            return new LoginDecision.Allowed();
        }
        if (notify) {
            this.notifications.attemptedJoin(attempt, ban,
                    this.countries.countryName(attempt.address()).orElse(null));
        }
        return new LoginDecision.Denied(event.message(), denial, ban, fallback);
    }

    private CompletableFuture<?> record(final LoginAttempt attempt, final Settings settings,
            final boolean addressAllowed) {
        if (!settings.alts().registerOnConnection()) {
            return CompletableFuture.completedFuture(null);
        }
        final String server = attempt.server() != null ? attempt.server()
                : this.scopes.thisServer().map(ServerScope::server).orElse(null);
        final boolean withAddress = addressAllowed && (server == null
                || !settings.alts().serversWithoutIpRegistration().contains(server));
        return Futures.logged(this.players.recordConnection(attempt.uuid(), attempt.name(),
                        this.clock.instant(), withAddress ? attempt.address() : null, server)
                .thenCompose(ignored -> withAddress
                        ? this.allowList.addressStored(attempt.address())
                        : CompletableFuture.<Void>completedFuture(null)),
                this.logger, "record the connection of " + attempt.name());
    }

}
