package net.serlith.sakurabans.core.message;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.template.TemplateType;
import net.serlith.sakurabans.core.model.ActorSources;
import net.serlith.sakurabans.core.model.PlayerCounts;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;

public final class Placeholders {

    public static final List<String> PLAYER_COUNT_TAGS = List.of("player_bans", "player_mutes",
            "player_warns", "player_kicks", "player_active_warns");

    public static final Set<String> PLAYER_COUNT_KEYS = Set.of("screen.ban",
            "screen.ban-temporary", "screen.ipban", "screen.ipban-temporary", "screen.kick",
            "victim.banned-admitted",
            "victim.banned-admitted-temporary", "victim.muted", "victim.muted-temporary",
            "victim.warned", "victim.warned-away", "dialog.muted-title", "dialog.warned-title",
            "chat.muted", "chat.muted-temporary", "chat.command-muted", "notify.ban",
            "notify.mute", "notify.warn", "notify.kick", "notify.unban", "notify.unmute",
            "notify.unwarn", "notify.attempt-join", "notify.attempt-chat",
            "notify.alts-auto-banned", "punish.ban", "punish.mute", "punish.warn", "punish.kick",
            "punish.failure.already-punished", "check.detail", "list.entry", "void.done",
            "delete.confirm", "delete.done");

    public static final String COUNTRY_TAG = "country";

    /** A revocation's reason in its own words ({@code <revoke_reason>}), or empty. */
    public static final String REVOKE_REASON_SUFFIX_TAG = "revoke_reason_suffix";

    public static final Set<String> COUNTRY_KEYS = Set.of("notify.attempt-join",
            "notify.attempt-geoip", "notify.alts.join", "alts.entry", "iphistory.entry",
            "check.detail", "screen.geoip", "geoip.result");

    private final MessageService messages;
    private final Formats formats;

    public Placeholders(final MessageService messages, final Formats formats) {
        this.messages = messages;
        this.formats = formats;
    }

    /**
     * {@code <victim> <operator> <reason> <duration> <remaining> <expires> <id> <display_id>
     * <scope> <type> <server> <revoker> <revoke_reason> <created>}.
     *
     * @param names the last known name of an account, from memory (never a lookup)
     * @param showAddresses whether the viewer may see addresses uncensored
     */
    public TagResolver punishment(final Punishment punishment, final Locale locale,
            final Instant now, final Function<UUID, Optional<String>> names,
            final boolean showAddresses) {
        final String revoker = punishment.end().flatMap(end -> end.actor())
                .map(Actor::operator).map(operator -> this.operator(operator, locale)).orElse("");
        final String revokeReason = punishment.end().flatMap(end -> end.reason()).orElse("");
        return TagResolver.resolver(
                Placeholder.unparsed("victim",
                        this.victim(punishment.victim(), locale, names, showAddresses)),
                Placeholder.unparsed("operator", this.operator(punishment.operator(), locale)),
                Placeholder.unparsed("reason", punishment.reason()),
                Placeholder.unparsed("duration", this.formats.length(punishment, locale)),
                Placeholder.unparsed("remaining", this.formats.remaining(punishment, now, locale)),
                Placeholder.unparsed("expires", this.formats.expiry(punishment, locale)),
                Placeholder.unparsed("created",
                        this.formats.instant(punishment.createdAt(), locale)),
                Placeholder.unparsed("id", Long.toString(punishment.id())),
                Placeholder.unparsed("display_id", punishment.displayId()),
                Placeholder.component("scope", this.messages.render(
                        scopeKey(punishment.scope()), locale,
                        Placeholder.unparsed("name", scopeName(punishment.scope())))),
                Placeholder.component("type",
                        this.messages.render(typeKey(punishment.type()), locale)),
                Placeholder.unparsed("server", punishment.originServer().orElse("")),
                Placeholder.unparsed("revoker", revoker),
                Placeholder.unparsed("revoke_reason", revokeReason));
    }

    /**
     * {@code <victim> <operator> <revoker>} once more, for each that is an account
     * {@code displayNames} knows: its display name in place of its name. Goes after
     * {@link #punishment}: the later resolver wins.
     */
    public TagResolver displayNames(final Punishment punishment,
            final Function<UUID, Optional<Component>> displayNames,
            final boolean showAddresses) {
        return displayNameTags(punishment, displayNames,
                address -> address(address, showAddresses));
    }

    /** {@link #displayNames} for the public line: see {@link #publicVictim}. */
    public TagResolver publicDisplayNames(final Punishment punishment,
            final Function<UUID, Optional<Component>> displayNames) {
        return displayNameTags(punishment, displayNames, InetAddresses::hide);
    }

    private static TagResolver displayNameTags(final Punishment punishment,
            final Function<UUID, Optional<Component>> displayNames,
            final Function<InetAddress, String> addresses) {
        final List<TagResolver> tags = new ArrayList<>();
        final Optional<Component> victim = switch (punishment.victim()) {
            case PlayerVictim player -> displayNames.apply(player.uuid());
            case CompositeVictim composite -> displayNames.apply(composite.uuid())
                    .map(shown -> Component.textOfChildren(shown, Component.text(
                            " (" + addresses.apply(composite.address()) + ")")));
            case AddressVictim address -> Optional.empty();
            case AddressRangeVictim range -> Optional.empty();
        };
        victim.ifPresent(shown -> tags.add(Placeholder.component("victim", shown)));
        displayName(punishment.operator(), displayNames)
                .ifPresent(shown -> tags.add(Placeholder.component("operator", shown)));
        punishment.end().flatMap(end -> end.actor()).map(Actor::operator)
                .flatMap(revoker -> displayName(revoker, displayNames))
                .ifPresent(shown -> tags.add(Placeholder.component("revoker", shown)));
        return TagResolver.resolver(tags);
    }

    private static Optional<Component> displayName(final Operator operator,
            final Function<UUID, Optional<Component>> displayNames) {
        return operator instanceof PlayerOperator player
                ? displayNames.apply(player.uuid())
                : Optional.empty();
    }

    /**
     * {@code <revoke_reason_suffix>}: {@code suffix} with {@code <revoke_reason>} when the
     * punishment was ended with a reason, else empty.
     */
    public TagResolver revokeReasonSuffix(final Punishment punishment, final MessageKey suffix,
            final Locale locale) {
        return this.revokeReasonSuffix(punishment.end().flatMap(end -> end.reason())
                .orElse(null), suffix, locale);
    }

    public TagResolver revokeReasonSuffix(final @Nullable String reason, final MessageKey suffix,
            final Locale locale) {
        return Placeholder.component(REVOKE_REASON_SUFFIX_TAG,
                reason == null || reason.isBlank()
                        ? Component.empty()
                        : this.messages.render(suffix, locale,
                                Placeholder.unparsed("revoke_reason", reason)));
    }

    public TagResolver playerCounts(final @Nullable PlayerCounts counts,
            final boolean shadowMutes, final Instant now) {
        return TagResolver.resolver(PLAYER_COUNT_TAGS.stream()
                .map(name -> Placeholder.unparsed(name, playerCount(counts, name, shadowMutes,
                        now)))
                .toList());
    }

    public static String playerCount(final @Nullable PlayerCounts counts, final String name,
            final boolean shadowMutes, final Instant now) {
        if (counts == null) {
            return "";
        }
        final long value = switch (name) {
            case "player_bans" -> counts.bans();
            case "player_mutes" -> shadowMutes ? counts.mutes() : counts.visibleMutes();
            case "player_warns" -> counts.warns();
            case "player_kicks" -> counts.kicks();
            case "player_active_warns" -> counts.activeWarns(now);
            default -> throw new IllegalArgumentException("not a player count: " + name);
        };
        return Long.toString(value);
    }

    public static TagResolver country(final @Nullable String name) {
        return Placeholder.unparsed(COUNTRY_TAG, name == null ? "" : name);
    }

    public static Optional<InetAddress> victimAddress(final Punishment punishment) {
        return switch (punishment.victim()) {
            case AddressVictim address -> Optional.of(address.address());
            case CompositeVictim composite -> Optional.of(composite.address());
            case PlayerVictim player -> Optional.empty();
            case AddressRangeVictim range -> Optional.empty();
        };
    }

    public static Optional<UUID> countedPlayer(final Punishment punishment) {
        return switch (punishment.victim()) {
            case PlayerVictim player -> Optional.of(player.uuid());
            case CompositeVictim composite -> Optional.of(composite.uuid());
            case AddressVictim address -> Optional.empty();
            case AddressRangeVictim range -> Optional.empty();
        };
    }

    public String operator(final Operator operator, final Locale locale) {
        return switch (operator) {
            case ConsoleOperator console ->
                    this.messages.renderPlain(MessageKey.OPERATOR_CONSOLE, locale);
            case PlayerOperator player -> player.name();
            case CustomOperator custom -> custom.name();
        };
    }

    public String duration(final Duration duration, final Locale locale) {
        return this.formats.approximate(duration, locale);
    }

    public String source(final String source, final Locale locale) {
        return ActorSources.RCON.equals(source)
                ? this.messages.renderPlain(MessageKey.SOURCE_RCON, locale)
                : source;
    }

    public String victim(final Victim victim, final Locale locale,
            final Function<UUID, Optional<String>> names, final boolean showAddresses) {
        return switch (victim) {
            case PlayerVictim player -> name(player.uuid(), names);
            case AddressVictim address -> address(address.address(), showAddresses);
            case CompositeVictim composite -> name(composite.uuid(), names) + " ("
                    + address(composite.address(), showAddresses) + ")";
            case AddressRangeVictim range -> showAddresses
                    ? range.network().getHostAddress() + "/" + range.prefixLength()
                    : InetAddresses.censor(range.network()) + "/" + range.prefixLength();
        };
    }

    /** For the public line: an address shows no part of itself, and a range no prefix. */
    public String publicVictim(final Victim victim, final Function<UUID, Optional<String>> names) {
        return switch (victim) {
            case PlayerVictim player -> name(player.uuid(), names);
            case AddressVictim address -> InetAddresses.hide(address.address());
            case CompositeVictim composite -> name(composite.uuid(), names) + " ("
                    + InetAddresses.hide(composite.address()) + ")";
            case AddressRangeVictim range -> InetAddresses.hide(range.network());
        };
    }

    private static String name(final UUID uuid, final Function<UUID, Optional<String>> names) {
        return names.apply(uuid).orElse(uuid.toString());
    }

    private static String address(final InetAddress address, final boolean showAddresses) {
        return showAddresses ? address.getHostAddress() : InetAddresses.censor(address);
    }

    private static MessageKey scopeKey(final Scope scope) {
        return switch (scope) {
            case GlobalScope global -> MessageKey.SCOPE_GLOBAL;
            case ServerScope server -> MessageKey.SCOPE_SERVER;
            case CategoryScope category -> MessageKey.SCOPE_CATEGORY;
        };
    }

    private static String scopeName(final Scope scope) {
        return switch (scope) {
            case GlobalScope global -> "";
            case ServerScope server -> server.server();
            case CategoryScope category -> category.category();
        };
    }

    public static MessageKey typeKey(final TemplateType type) {
        return switch (type) {
            case IP_BAN -> MessageKey.TYPE_IPBAN;
            case IP_MUTE -> MessageKey.TYPE_IPMUTE;
            case BAN, MUTE, WARN, KICK -> typeKey(type.punishment());
        };
    }

    public static MessageKey typeKey(final PunishmentType type) {
        return switch (type) {
            case BAN -> MessageKey.TYPE_BAN;
            case MUTE -> MessageKey.TYPE_MUTE;
            case WARN -> MessageKey.TYPE_WARN;
            case KICK -> MessageKey.TYPE_KICK;
        };
    }
}
