package net.serlith.sakurabans.core.enforce;

import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.serlith.sakurabans.api.event.EventPriority;
import net.serlith.sakurabans.api.event.Subscription;
import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.player.AltEntry;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.core.alts.AltService;
import net.serlith.sakurabans.core.configuration.ConfigService;
import net.serlith.sakurabans.core.configuration.settings.AltAutoBan;
import net.serlith.sakurabans.core.configuration.settings.Settings;
import net.serlith.sakurabans.core.event.SakuraEventBus;
import net.serlith.sakurabans.core.event.SakuraPunishmentCreatedEvent;
import net.serlith.sakurabans.core.model.ActorSources;
import net.serlith.sakurabans.core.model.LoginAttempt;
import net.serlith.sakurabans.core.notify.NotificationService;
import net.serlith.sakurabans.core.permission.ExemptionService;
import net.serlith.sakurabans.core.punish.SakuraPunishmentService;
import net.serlith.sakurabans.core.storage.repository.AltPolicy;
import net.serlith.sakurabans.core.storage.repository.MetaRepository;
import net.serlith.sakurabans.core.sync.SyncPacket;
import net.serlith.sakurabans.core.sync.SyncService;
import net.serlith.sakurabans.core.util.Futures;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.*;
import java.util.concurrent.CompletableFuture;

public final class AltAutoBans {

    /** The source of every automatic ban: how they are recognised and rolled back. */
    public static final String SOURCE = ActorSources.AUTO;
    static final String ACCEPTED = "alts_auto_ban_accepted";

    private final ConfigService config;
    private final AltService alts;
    private final AltPolicy policy;
    private final SakuraPunishmentService punishments;
    private final ExemptionService exemption;
    private final MetaRepository meta;
    private final SakuraEventBus events;
    private final NotificationService notifications;
    private final SyncService sync;
    private final InstantSource clock;
    private final ComponentLogger logger;
    private final List<Subscription> subscriptions = new ArrayList<>();

    public AltAutoBans(final ConfigService config, final AltService alts, final AltPolicy policy,
            final SakuraPunishmentService punishments, final ExemptionService exemption,
            final MetaRepository meta, final SakuraEventBus events,
            final NotificationService notifications, final SyncService sync,
            final InstantSource clock, final ComponentLogger logger) {
        this.config = config;
        this.alts = alts;
        this.policy = policy;
        this.punishments = punishments;
        this.exemption = exemption;
        this.meta = meta;
        this.events = events;
        this.notifications = notifications;
        this.sync = sync;
        this.clock = clock;
        this.logger = logger;
    }

    public void start() {
        this.subscriptions.add(this.events.subscribe(SakuraPunishmentCreatedEvent.class,
                EventPriority.MONITOR, event -> this.banned(event.punishment())));
    }

    public void stop() {
        this.subscriptions.forEach(Subscription::unsubscribe);
        this.subscriptions.clear();
    }

    public CompletableFuture<Boolean> accepted() {
        return this.meta.get(ACCEPTED).thenApply(Optional::isPresent);
    }

    /** True when a mode is set but {@code /sb accept alts} hasn't been run yet. */
    public CompletableFuture<Boolean> pending() {
        if (this.config.settings().alts().autoBan() == AltAutoBan.DISABLED) {
            return CompletableFuture.completedFuture(false);
        }
        return this.accepted().thenApply(accepted -> !accepted);
    }

    /** Stores the acceptance; false when it was already given. */
    public CompletableFuture<Boolean> accept() {
        return this.meta.putIfAbsent(ACCEPTED, this.clock.instant().toString());
    }

    /**
     * How many accounts a ban of {@code player} would also ban, when more than
     * {@code alts.auto-ban-confirm-above} and the feature is on; empty otherwise.
     */
    public CompletableFuture<OptionalInt> needsConfirmation(final UUID player) {
        final Settings.Alts settings = this.config.settings().alts();
        if (settings.autoBan() == AltAutoBan.DISABLED) {
            return CompletableFuture.completedFuture(OptionalInt.empty());
        }
        return this.accepted().thenCompose(accepted -> !accepted
                ? CompletableFuture.completedFuture(OptionalInt.empty())
                : this.candidates(player).thenApply(found ->
                        found.size() > settings.autoBanConfirmAbove()
                                ? OptionalInt.of(found.size())
                                : OptionalInt.empty()));
    }

    private CompletableFuture<List<AltEntry>> candidates(final UUID player) {
        final Settings settings = this.config.settings();
        return this.alts.alts(player, settings.enforcement().addressStrictness())
                .thenApply(found -> AltService.visible(found, settings.alts().hiddenPlayers())
                        .stream()
                        .filter(alt -> !this.policy.allowedAccounts()
                                .contains(alt.account().uuid()))
                        .toList());
    }

    private void banned(final Punishment ban) {
        if (ban.type() != PunishmentType.BAN || SOURCE.equals(ban.source())
                || this.config.settings().alts().autoBan() == AltAutoBan.DISABLED) {
            return;
        }
        final UUID player = switch (ban.victim()) {
            case PlayerVictim victim -> victim.uuid();
            case CompositeVictim victim -> victim.uuid();
            default -> null;
        };
        if (player == null) {
            return;
        }
        Futures.logged(this.accepted().thenCompose(accepted -> !accepted
                        ? CompletableFuture.completedFuture(null)
                        : this.candidates(player).thenCompose(found -> this.banAll(ban, found))),
                this.logger, "ban the linked accounts of #" + ban.id());
    }

    private CompletableFuture<Void> banAll(final Punishment ban, final List<AltEntry> found) {
        final List<CompletableFuture<Optional<String>>> bans = new ArrayList<>();
        for (final AltEntry alt : found) {
            bans.add(this.banOne(ban, alt.account().uuid(), alt.account().name()));
        }
        return Futures.allOf(bans).thenAccept(results -> {
            final List<String> names = results.stream().flatMap(Optional::stream).toList();
            this.announce(ban, names);
        });
    }

    private void announce(final Punishment ban, final List<String> names) {
        if (names.isEmpty()) {
            return;
        }
        // One summary, here and on the other instances, instead of one notice per account.
        this.notifications.altsAutoBanned(ban, names);
        this.sync.publish(new SyncPacket.AltsAutoBannedPacket(ban.id(), names));
    }

    /** The account's name when it was banned; empty when skipped (exempt, already banned). */
    private CompletableFuture<Optional<String>> banOne(final Punishment ban, final UUID account,
            final String name) {
        final Actor actor = Actor.of(ban.operator(), SOURCE);
        return this.exemption.isExempt(actor, account, PunishmentType.BAN)
                .thenCompose(exempt -> {
                    if (exempt) {
                        return CompletableFuture.completedFuture(Optional.<String>empty());
                    }
                    final Instant now = this.clock.instant();
                    final Duration remaining = ban.expiresAt()
                            .map(expiry -> Duration.between(now, expiry))
                            .orElse(null);
                    if (remaining != null && !remaining.isPositive()) {
                        return CompletableFuture.completedFuture(Optional.<String>empty());
                    }
                    final DraftPunishment draft = DraftPunishment.builder(PunishmentType.BAN,
                                    PlayerVictim.of(account), actor)
                            .scope(ban.scope())
                            .reason(ban.reason())
                            .duration(remaining)
                            .build();
                    // The first ban was within the operator's limits; its copies are too.
                    // Its flags announced that command only: these are announced on their own,
                    // with the one summary, whatever the network's default is.
                    return this.punishments.punish(draft, PunishOptions.builder()
                                    .visibility(Visibility.NORMAL)
                                    .bypassLimits(true)
                                    .build())
                            .thenApply(result -> result instanceof PunishResult.Success
                                    ? Optional.of(name)
                                    : Optional.<String>empty());
                });
    }

    /**
     * {@code ON_JOIN}: after the login check found {@code bans} for a joining account, an
     * address or composite ban of someone else that reaches it bans the account itself. Runs
     * after the decision, never waited for: the join is already denied by that ban.
     */
    public void joined(final LoginAttempt attempt, final List<Punishment> bans) {
        final Settings settings = this.config.settings();
        if (!settings.alts().autoBan().bansOnDeniedJoin() || bans.isEmpty()) {
            return;
        }
        final boolean own = own(attempt, bans);
        final Punishment through = bans.stream()
                .filter(ban -> ban.victim() instanceof AddressVictim
                        || ban.victim() instanceof CompositeVictim)
                .findFirst()
                .orElse(null);
        if (own || through == null || this.policy.allowedAccounts().contains(attempt.uuid())
                || settings.alts().hiddenPlayers().hidesPlayer(attempt.uuid(), attempt.name())) {
            return;
        }
        Futures.logged(this.accepted().thenCompose(accepted -> !accepted
                        ? CompletableFuture.completedFuture(null)
                        : this.banOne(through, attempt.uuid(), attempt.name())
                                .thenAccept(name -> this.announce(through,
                                        name.stream().toList()))),
                this.logger, "ban " + attempt.name() + " for joining under #" + through.id());
    }

    /**
     * {@code ON_JOIN_LINKED}: after the login check let an account in, a ban of one of the
     * accounts {@code /alts} lists for it is copied to it and to every listed account that has
     * none. Runs after the decision, never waited for: the new ban disconnects the account.
     * {@code bans} are the ones the check found and let pass (a server without login check).
     */
    public CompletableFuture<Void> admitted(final LoginAttempt attempt,
            final List<Punishment> bans) {
        final Settings settings = this.config.settings();
        if (settings.alts().autoBan() != AltAutoBan.ON_JOIN_LINKED || own(attempt, bans)
                || this.policy.allowedAccounts().contains(attempt.uuid())
                || settings.alts().hiddenPlayers().hidesPlayer(attempt.uuid(), attempt.name())) {
            return CompletableFuture.completedFuture(null);
        }
        return Futures.logged(this.accepted().thenCompose(accepted -> !accepted
                        ? CompletableFuture.<Void>completedFuture(null)
                        : this.candidates(attempt.uuid())
                                .thenCompose(found -> this.banLinked(attempt, found))),
                this.logger, "ban " + attempt.name() + " for joining with a banned alt");
    }

    private CompletableFuture<Void> banLinked(final LoginAttempt attempt,
            final List<AltEntry> found) {
        final AltEntry banned = found.stream()
                .filter(alt -> alt.activePunishments().contains(PunishmentType.BAN))
                .findFirst()
                .orElse(null);
        if (banned == null) {
            return CompletableFuture.completedFuture(null);
        }
        final CompletableFuture<Void> nothing = CompletableFuture.completedFuture(null);
        return this.punishments.query(PunishmentQuery.builder()
                        .applicableTo(PunishmentQuery.Applicability.of(banned.account().uuid(),
                                null, AddressStrictness.LENIENT))
                        .types(PunishmentType.BAN)
                        .activeOnly(true)
                        .order(PunishmentQuery.Order.NEWEST_FIRST)
                        .pageSize(1)
                        .build())
                .thenCompose(page -> {
                    if (page.items().isEmpty()) {
                        return nothing;
                    }
                    final Punishment ban = page.items().getFirst();
                    final List<CompletableFuture<Optional<String>>> bans = new ArrayList<>();
                    bans.add(this.banOne(ban, attempt.uuid(), attempt.name()));
                    for (final AltEntry alt : found) {
                        if (!alt.activePunishments().contains(PunishmentType.BAN)) {
                            bans.add(this.banOne(ban, alt.account().uuid(),
                                    alt.account().name()));
                        }
                    }
                    return Futures.allOf(bans).thenAccept(results -> this.announce(ban,
                            results.stream().flatMap(Optional::stream).toList()));
                });
    }

    private static boolean own(final LoginAttempt attempt, final List<Punishment> bans) {
        return bans.stream().anyMatch(ban -> switch (ban.victim()) {
            case PlayerVictim victim -> victim.uuid().equals(attempt.uuid());
            case CompositeVictim victim -> victim.uuid().equals(attempt.uuid());
            default -> false;
        });
    }
}
