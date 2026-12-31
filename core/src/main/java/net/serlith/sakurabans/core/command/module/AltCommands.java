package net.serlith.sakurabans.core.command.module;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.serlith.sakurabans.api.model.AddressRecord;
import net.serlith.sakurabans.api.model.AddressStrictness;
import net.serlith.sakurabans.api.model.AddressVictim;
import net.serlith.sakurabans.api.model.PlayerProfileView;
import net.serlith.sakurabans.api.player.AltEntry;
import net.serlith.sakurabans.core.alts.AltService;
import net.serlith.sakurabans.core.command.*;
import net.serlith.sakurabans.core.command.parser.StrictnessOrPageParser;
import net.serlith.sakurabans.core.command.parser.TargetParser;
import net.serlith.sakurabans.core.command.parser.TokenParser;
import net.serlith.sakurabans.core.configuration.ConfigService;
import net.serlith.sakurabans.core.configuration.settings.Settings;
import net.serlith.sakurabans.core.geoip.CountryLookup;
import net.serlith.sakurabans.core.message.Formats;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.message.Placeholders;
import net.serlith.sakurabans.core.model.ResolvedTarget;
import net.serlith.sakurabans.core.model.SakuraPage;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.platform.OnlinePlayer;
import net.serlith.sakurabans.core.platform.Platform;
import net.serlith.sakurabans.core.player.OnlinePresence;
import net.serlith.sakurabans.core.player.TargetResolver;
import net.serlith.sakurabans.core.storage.repository.PlayerRepository;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.parser.standard.IntegerParser;
import org.incendo.cloud.parser.standard.StringParser;
import org.incendo.cloud.type.Either;

import java.net.InetAddress;
import java.time.InstantSource;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

public final class AltCommands implements CommandModule {

    private final CommandRegistrar registrar;
    private final CommandRunner runner;
    private final Pager pager;
    private final Replies replies;
    private final Formats formats;
    private final TargetParser targetParser;
    private final TargetResolver targets;
    private final PlayerRepository players;
    private final InstantSource clock;
    private final AltService alts;
    private final Platform platform;
    private final ConfigService config;
    private final CountryLookup countries;
    private final OnlinePresence presence;

    public AltCommands(final CommandRegistrar registrar, final CommandRunner runner,
            final Pager pager, final Replies replies, final Formats formats,
            final TargetParser targetParser,
            final TargetResolver targets, final PlayerRepository players,
            final InstantSource clock, final AltService alts, final Platform platform,
            final ConfigService config, final CountryLookup countries,
            final OnlinePresence presence) {
        this.registrar = registrar;
        this.runner = runner;
        this.pager = pager;
        this.replies = replies;
        this.formats = formats;
        this.targetParser = targetParser;
        this.targets = targets;
        this.players = players;
        this.clock = clock;
        this.alts = alts;
        this.platform = platform;
        this.config = config;
        this.countries = countries;
        this.presence = presence;
    }

    @Override
    public void register(final CommandManager<CommandActor> manager) {
        this.registrar.builder(manager, "alts", MessageKey.COMMAND_DESCRIPTION_ALTS)
                .ifPresent(builder -> manager.command(builder.permission(Permissions.ALTS_CHECK)
                        .required("target", this.targetParser.descriptor())
                        // "/alts <target> 2" too: a number in the strictness' place is the page.
                        .optional("strictness", StrictnessOrPageParser.descriptor())
                        .optional("page", IntegerParser.integerParser(1))
                        .futureHandler(context -> this.runner.run(context.sender(),
                                () -> this.alts(context)))));
        this.registrar.builder(manager, "ipreport", MessageKey.COMMAND_DESCRIPTION_IPREPORT)
                .ifPresent(builder -> manager.command(builder
                        .permission(Permissions.ALTS_IPREPORT)
                        .futureHandler(context -> this.runner.run(context.sender(),
                                () -> this.ipReport(context.sender())))));
        this.registrar.builder(manager, "iphistory", MessageKey.COMMAND_DESCRIPTION_IPHISTORY)
                .ifPresent(builder -> manager.command(builder
                        .permission(Permissions.ALTS_IPHISTORY)
                        .required("target", this.targetParser.descriptor())
                        .futureHandler(context -> this.runner.run(context.sender(),
                                () -> this.ipHistory(context)))));
        this.registrar.builder(manager, "namehistory",
                        MessageKey.COMMAND_DESCRIPTION_NAMEHISTORY)
                .ifPresent(builder -> manager.command(builder
                        .permission(Permissions.ALTS_NAMEHISTORY)
                        .required("target", this.targetParser.descriptor())
                        .futureHandler(context -> this.runner.run(context.sender(),
                                () -> this.player(context, this::nameHistory)))));
        this.registrar.builder(manager, SakuraCommands.ROOT,
                        MessageKey.COMMAND_DESCRIPTION_UNLINK)
                .ifPresent(builder -> manager.command(builder.literal("unlink")
                        .permission(Permissions.ALTS_UNLINK)
                        .required("target", this.targetParser.descriptor())
                        .optional("address", TokenParser.descriptor())
                        .futureHandler(context -> this.runner.run(context.sender(),
                                () -> this.player(context, (actor, player) ->
                                        this.unlink(context, actor, player))))));
        this.registrar.builder(manager, "lastuuid", MessageKey.COMMAND_DESCRIPTION_LASTUUID)
                .ifPresent(builder -> manager.command(builder
                        .permission(Permissions.ALTS_LASTUUID)
                        .required("name", StringParser.stringParser())
                        .futureHandler(context -> this.runner.run(context.sender(),
                                () -> this.lastUuid(context)))));
    }

    @FunctionalInterface
    private interface PlayerAction {
        CompletableFuture<?> run(CommandActor actor, ResolvedTarget.Player player);
    }

    private CompletableFuture<?> player(final CommandContext<CommandActor> context,
            final PlayerAction action) {
        final CommandActor actor = context.sender();
        return this.targets.resolve(context.get("target")).thenCompose(target -> {
            if (target instanceof ResolvedTarget.Player player) {
                return action.run(actor, player);
            }
            this.runner.send(actor, MessageKey.COMMAND_PLAYER_REQUIRED,
                    Placeholder.unparsed("input", HistoryCommands.targetName(target)));
            return CompletableFuture.completedFuture(null);
        });
    }

    private CompletableFuture<?> alts(final CommandContext<CommandActor> context) {
        final CommandActor actor = context.sender();
        return this.targets.resolve(context.get("target")).thenCompose(target -> switch (target) {
            case ResolvedTarget.Player player -> this.alts(context, actor, player);
            case ResolvedTarget.Address address -> this.altsAt(context, actor,
                    address.address());
            default -> {
                this.runner.send(actor, MessageKey.COMMAND_PLAYER_REQUIRED,
                        Placeholder.unparsed("input", HistoryCommands.targetName(target)));
                yield CompletableFuture.<Void>completedFuture(null);
            }
        });
    }

    private CompletableFuture<Void> alts(final CommandContext<CommandActor> context,
            final CommandActor actor, final ResolvedTarget.Player player) {
        final Optional<Either<AddressStrictness, Integer>> first = context.optional("strictness");
        final Optional<AddressStrictness> given = first.flatMap(Either::primary);
        final AddressStrictness strictness = given.orElseGet(() -> this.config.settings()
                .enforcement().addressStrictness());
        final String name = PunishCommands.displayName(player);
        // The arrows repeat the command, with the strictness when one was given.
        final String command = this.registrar.label("alts").orElse("alts") + " " + name
                + given.map(found -> " " + found.name().toLowerCase(Locale.ROOT)).orElse("");
        return this.alts.alts(player.uuid(), strictness).thenCompose(found -> this.list(context,
                actor, found, command, MessageKey.ALTS_NONE, MessageKey.ALTS_HEADER,
                TagResolver.resolver(Placeholder.unparsed("name", name),
                        Placeholder.unparsed("strictness",
                                strictness.name().toLowerCase(Locale.ROOT)))));
    }

    /** Who used an address: the strictness says how far an account's links go, so it has none. */
    private CompletableFuture<Void> altsAt(final CommandContext<CommandActor> context,
            final CommandActor actor, final InetAddress address) {
        // The arrows repeat the command with the address as typed, never the censored one.
        final String command = this.registrar.label("alts").orElse("alts") + " "
                + InetAddresses.normalize(address).getHostAddress();
        return this.alts.altsAt(address).thenCompose(found -> this.list(context, actor, found,
                command, MessageKey.ALTS_ADDRESS_NONE, MessageKey.ALTS_ADDRESS_HEADER,
                Placeholder.unparsed("address",
                        this.replies.victim(actor, AddressVictim.of(address)))));
    }

    private CompletableFuture<Void> list(final CommandContext<CommandActor> context,
            final CommandActor actor, final List<AltEntry> found, final String command,
            final MessageKey none, final MessageKey header, final TagResolver subject) {
        final Optional<Either<AddressStrictness, Integer>> first = context.optional("strictness");
        final int page = context.<Integer>optional("page")
                .or(() -> first.flatMap(Either::fallback))
                .orElse(1);
        final List<AltEntry> alts = actor.hasPermission(Permissions.ALTS_VIEW_HIDDEN)
                ? found
                : AltService.visible(found, this.config.settings().alts().hiddenPlayers());
        if (alts.isEmpty()) {
            this.runner.send(actor, none, subject);
            return CompletableFuture.completedFuture(null);
        }
        final Locale locale = this.runner.locale(actor);
        final int from = (int) Math.min((long) (page - 1) * HistoryCommands.PAGE_SIZE,
                alts.size());
        final List<AltEntry> shown = alts.subList(from,
                Math.min(from + HistoryCommands.PAGE_SIZE, alts.size()));
        return this.presence.online(shown.stream().map(alt -> alt.account().uuid()).toList())
                .thenAccept(online -> this.pager.send(actor, header, TagResolver.resolver(subject,
                        Placeholder.unparsed("count", Integer.toString(alts.size()))),
                        new SakuraPage<>(shown, alts.size(), page, HistoryCommands.PAGE_SIZE),
                        command, alt -> this.runner.render(actor, MessageKey.ALTS_ENTRY,
                        Placeholder.unparsed("name", alt.account().name()),
                        Placeholder.unparsed("last_seen",
                                this.formats.instant(alt.account().lastSeen(), locale)),
                        Placeholder.unparsed("addresses", alt.sharedAddresses().stream()
                                .map(address -> this.replies.address(actor, address))
                                .collect(Collectors.joining(", "))),
                        Placeholders.country(alt.sharedAddresses().stream()
                                .map(this.countries::countryName)
                                .flatMap(Optional::stream)
                                .distinct()
                                .collect(Collectors.joining(", "))),
                        Placeholder.component("online", online.contains(alt.account().uuid())
                                ? this.runner.render(actor, MessageKey.ALTS_ONLINE)
                                : Component.empty()),
                        Placeholder.component("punished", alt.activePunishments().isEmpty()
                                ? Component.empty()
                                : this.runner.render(actor, MessageKey.ALTS_PUNISHED,
                                        Placeholder.component("types", Component.join(
                                                JoinConfiguration.commas(true),
                                                alt.activePunishments().stream().sorted()
                                                        .map(type -> this.runner.render(actor,
                                                                Placeholders.typeKey(type)))
                                                        .toList())))))));
    }

    /**
     * Online players grouped by the address they joined from, each with the accounts recorded on
     * it that are online nowhere. An address with one account in all is left out.
     */
    private CompletableFuture<Void> ipReport(final CommandActor actor) {
        final Map<InetAddress, List<String>> groups = new LinkedHashMap<>();
        final Settings.HiddenPlayers hidden = actor.hasPermission(Permissions.ALTS_VIEW_HIDDEN)
                ? Settings.HiddenPlayers.NONE
                : this.config.settings().alts().hiddenPlayers();
        for (final OnlinePlayer player : this.platform.onlinePlayers()) {
            if (hidden.hidesPlayer(player.uuid(), player.name())
                    || hidden.hidesAddress(player.address())) {
                continue;
            }
            groups.computeIfAbsent(InetAddresses.normalize(player.address()),
                    ignored -> new ArrayList<>()).add(player.name());
        }
        return this.alts.recordedOn(groups.keySet()).thenCompose(recorded -> {
            final Set<UUID> accounts = recorded.values().stream()
                    .flatMap(List::stream)
                    .map(PlayerProfileView::uuid)
                    .collect(Collectors.toSet());
            return this.presence.online(accounts).thenAccept(online -> {
                final Map<InetAddress, List<String>> offline = new HashMap<>();
                recorded.forEach((address, profiles) -> offline.put(address, profiles.stream()
                        .filter(profile -> !online.contains(profile.uuid()))
                        .filter(profile -> !hidden.hidesPlayer(profile.uuid(), profile.name()))
                        .map(PlayerProfileView::name)
                        .sorted()
                        .toList()));
                this.ipReport(actor, groups, offline);
            });
        });
    }

    private void ipReport(final CommandActor actor, final Map<InetAddress, List<String>> groups,
            final Map<InetAddress, List<String>> offline) {
        groups.entrySet().removeIf(group -> group.getValue().size()
                + offline.getOrDefault(group.getKey(), List.of()).size() < 2);
        if (groups.isEmpty()) {
            this.runner.send(actor, MessageKey.IPREPORT_NONE);
            return;
        }
        this.runner.send(actor, MessageKey.IPREPORT_HEADER,
                Placeholder.unparsed("count", Integer.toString(groups.size())));
        groups.forEach((address, names) -> {
            final List<String> others = offline.getOrDefault(address, List.of());
            this.runner.send(actor, MessageKey.IPREPORT_ENTRY,
                    Placeholder.unparsed("address", this.replies.victim(actor,
                            AddressVictim.of(address))),
                    Placeholder.unparsed("names", String.join(", ", names.stream().sorted()
                            .toList())),
                    Placeholder.component("offline", others.isEmpty()
                            ? Component.empty()
                            : this.runner.render(actor, MessageKey.IPREPORT_OFFLINE,
                                    Placeholder.unparsed("names", String.join(", ", others)),
                                    Placeholder.unparsed("count",
                                            Integer.toString(others.size())))));
        });
    }

    private CompletableFuture<?> unlink(final CommandContext<CommandActor> context,
            final CommandActor actor, final ResolvedTarget.Player player) {
        final String name = PunishCommands.displayName(player);
        final Optional<String> text = context.optional("address");
        final InetAddress address = text.flatMap(InetAddresses::parseLiteral).orElse(null);
        if (text.isPresent() && address == null) {
            this.runner.send(actor, MessageKey.UNLINK_NOT_ADDRESS,
                    Placeholder.unparsed("input", text.get()));
            return CompletableFuture.completedFuture(null);
        }
        return this.players.forget(player.uuid(), address, actor.asActor(), this.clock.instant())
                .thenAccept(removed -> this.runner.send(actor, removed == 0
                                ? MessageKey.UNLINK_NONE
                                : MessageKey.UNLINK_DONE,
                        Placeholder.unparsed("name", name),
                        Placeholder.unparsed("count", Integer.toString(removed))));
    }

    private CompletableFuture<?> ipHistory(final CommandContext<CommandActor> context) {
        if (this.config.settings().alts().iphistoryConsoleOnly() && !context.sender().console()) {
            this.runner.send(context.sender(), MessageKey.RESET_CONSOLE_ONLY);
            return CompletableFuture.completedFuture(null);
        }
        return this.player(context, this::ipHistory);
    }

    private CompletableFuture<?> ipHistory(final CommandActor actor,
            final ResolvedTarget.Player player) {
        final String name = PunishCommands.displayName(player);
        return this.players.addresses(player.uuid()).thenAccept(addresses -> {
            if (addresses.isEmpty()) {
                this.runner.send(actor, MessageKey.IPHISTORY_NONE,
                        Placeholder.unparsed("name", name));
                return;
            }
            this.runner.send(actor, MessageKey.IPHISTORY_HEADER,
                        Placeholder.unparsed("name", name));
            for (final AddressRecord record : addresses) {
                this.runner.send(actor, MessageKey.IPHISTORY_ENTRY,
                        Placeholder.unparsed("address",
                                this.address(actor, record.address())),
                        Placeholder.unparsed("first_seen", this.formats.instant(
                                record.firstSeen(), this.runner.locale(actor))),
                        Placeholder.unparsed("last_seen", this.formats.instant(
                                record.lastSeen(), this.runner.locale(actor))),
                        Placeholder.unparsed("server", record.lastServer().orElse("")),
                        this.replies.country(record.address()));
            }
        });
    }

    private CompletableFuture<?> nameHistory(final CommandActor actor,
            final ResolvedTarget.Player player) {
        final String name = PunishCommands.displayName(player);
        return this.players.names(player.uuid()).thenAccept(names -> {
            if (names.isEmpty()) {
                this.runner.send(actor, MessageKey.NAMEHISTORY_NONE,
                        Placeholder.unparsed("name", name));
                return;
            }
            this.runner.send(actor, MessageKey.NAMEHISTORY_HEADER,
                        Placeholder.unparsed("name", name));
            names.forEach(record -> this.runner.send(actor, MessageKey.NAMEHISTORY_ENTRY,
                    Placeholder.unparsed("name", record.name()),
                    Placeholder.unparsed("first_seen", this.formats.instant(record.firstSeen(),
                            this.runner.locale(actor))),
                    Placeholder.unparsed("last_seen", this.formats.instant(record.lastSeen(),
                            this.runner.locale(actor)))));
        });
    }

    private CompletableFuture<?> lastUuid(final CommandContext<CommandActor> context) {
        final CommandActor actor = context.sender();
        final String name = context.get("name");
        return this.players.lastUuid(name).thenAccept(uuid -> uuid.ifPresentOrElse(
                found -> this.runner.send(actor, MessageKey.LASTUUID_RESULT,
                        Placeholder.unparsed("name", name),
                        Placeholder.unparsed("uuid", found.toString())),
                () -> this.runner.send(actor, MessageKey.LASTUUID_NONE,
                        Placeholder.unparsed("name", name))));
    }

    private String address(final CommandActor actor, final InetAddress address) {
        return this.replies.showAddresses(actor) ? address.getHostAddress()
                : InetAddresses.censor(address);
    }
}
