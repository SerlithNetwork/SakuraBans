package net.serlith.sakurabans.core.command.module;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.OverridePolicy;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.api.template.TemplateInfo;
import net.serlith.sakurabans.api.template.TemplateType;
import net.serlith.sakurabans.api.validation.ValidationException;
import net.serlith.sakurabans.api.validation.Validator;
import net.serlith.sakurabans.core.admin.InstanceRegistry;
import net.serlith.sakurabans.core.command.*;
import net.serlith.sakurabans.core.command.parser.QuotedTokens;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.message.Placeholders;
import net.serlith.sakurabans.core.model.ResolvedTarget;
import net.serlith.sakurabans.core.model.SakuraPunishResult;
import net.serlith.sakurabans.core.player.NameCache;
import net.serlith.sakurabans.core.scope.SakuraScopeService;
import net.serlith.sakurabans.core.storage.repository.InstanceRepository;
import net.serlith.sakurabans.core.util.Futures;
import org.incendo.cloud.parser.flag.FlagContext;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * What the punish commands ({@link PunishCommands}) and {@code /punish} ({@link LadderCommands})
 * share: reading their flags, the victim, the scope check and the replies. Stateless; each
 * module makes one from the collaborators it is given.
 */
final class PunishSupport {

    private final CommandRegistrar registrar;
    private final CommandRunner runner;
    private final Replies replies;
    private final NameCache names;
    private final SakuraScopeService scopes;
    private final ScopeAccess scopeAccess;
    private final InstanceRegistry registry;

    PunishSupport(final CommandRegistrar registrar, final CommandRunner runner,
            final Replies replies, final NameCache names, final SakuraScopeService scopes,
            final ScopeAccess scopeAccess, final InstanceRegistry registry) {
        this.registrar = registrar;
        this.runner = runner;
        this.replies = replies;
        this.names = names;
        this.scopes = scopes;
        this.scopeAccess = scopeAccess;
        this.registry = registry;
    }

    /** The command of a type that takes its presets (and an open duration). */
    static String plain(final PunishmentType type) {
        return type.name().toLowerCase(Locale.ROOT);
    }

    /** The command of a template type: {@code ban}, {@code ipban}, ... */
    static String plain(final TemplateType type) {
        return type.key();
    }

    /** {@code <type>}: a template type by its name in the language file. */
    TagResolver templateType(final CommandActor actor, final TemplateType type) {
        return Placeholder.component("type",
                this.runner.render(actor, Placeholders.typeKey(type)));
    }

    TagResolver command(final String command) {
        return Placeholder.unparsed("command", this.registrar.label(command).orElse(command));
    }

    /**
     * Whether the actor may punish on the scope that results: one given on the command needs
     * its node, one the template fixes needs none, and the default needs the default's.
     */
    boolean scopeAllowed(final CommandActor actor, final @Nullable Scope given,
            final @Nullable TemplateInfo template) {
        if (given == null && template != null && template.scope().isPresent()) {
            return true;
        }
        final Optional<Scope> checked = Optional.ofNullable(given);
        if (checked.isPresent() && !this.scopeAccess.mayUse(actor, checked.get())) {
            this.runner.send(actor, MessageKey.COMMAND_SCOPE_NO_PERMISSION,
                    Placeholder.unparsed("scope", this.scopes.format(checked.get())));
            return false;
        }
        if (checked.isEmpty() && !this.scopeAccess.mayUseDefault(actor)) {
            this.runner.send(actor, MessageKey.COMMAND_SCOPE_DEFAULT_NO_PERMISSION);
            return false;
        }
        return true;
    }

    @Nullable List<EvidenceRef> evidence(final CommandActor actor, final FlagContext flags) {
        final List<EvidenceRef> evidence = new ArrayList<>();
        for (final String text : flags.<String>getAll(PunishFlags.EVIDENCE)) {
            try {
                evidence.add(EvidenceRef.of(text));
            } catch (final ValidationException e) {
                this.runner.send(actor, MessageKey.COMMAND_INVALID,
                        Placeholder.unparsed("details", e.getMessage()));
                return null;
            }
        }
        return evidence;
    }

    // -r "" is an empty reason, as an empty quoted value is anywhere else.
    static @Nullable String reason(final FlagContext flags) {
        return flags.<String>getValue(PunishFlags.REASON).map(String::strip)
                .filter(text -> !text.isEmpty() && !text.equals("\"\"")).orElse(null);
    }

    @Nullable Victim victim(final CommandActor actor, final String ipPermission,
            final String rangePermission, final ResolvedTarget target, final boolean address) {
        return switch (target) {
            case ResolvedTarget.Player player -> {
                if (player.name() != null) {
                    this.names.put(player.uuid(), player.name());
                }
                if (!address) {
                    yield PlayerVictim.of(player.uuid());
                }
                if (!actor.hasPermission(ipPermission)) {
                    this.runner.send(actor, MessageKey.COMMAND_ADDRESS_NO_PERMISSION);
                    yield null;
                }
                if (player.lastAddress() == null) {
                    this.runner.send(actor, MessageKey.COMMAND_NO_ADDRESS,
                            Placeholder.unparsed("name", PunishCommands.displayName(player)));
                    yield null;
                }
                yield CompositeVictim.of(player.uuid(), player.lastAddress());
            }
            case ResolvedTarget.Address found -> {
                if (!actor.hasPermission(ipPermission)) {
                    this.runner.send(actor, MessageKey.COMMAND_ADDRESS_NO_PERMISSION);
                    yield null;
                }
                yield AddressVictim.of(found.address());
            }
            case ResolvedTarget.Range range -> {
                if (!actor.hasPermission(rangePermission)) {
                    this.runner.send(actor, MessageKey.COMMAND_RANGE_NO_PERMISSION);
                    yield null;
                }
                // A range of one address would be another victim than the address itself.
                final InetAddress network = range.range().network();
                if (range.range().prefixLength() == network.getAddress().length * 8) {
                    this.runner.send(actor, MessageKey.COMMAND_RANGE_SINGLE_ADDRESS,
                            Placeholder.unparsed("input", network.getHostAddress() + "/"
                                    + range.range().prefixLength()),
                            Placeholder.unparsed("address", network.getHostAddress()));
                    yield null;
                }
                yield range.range();
            }
            case ResolvedTarget.PunishmentId id -> {
                this.runner.send(actor, MessageKey.COMMAND_ID_NOT_ALLOWED);
                yield null;
            }
            case ResolvedTarget.Unknown unknown -> {
                this.runner.send(actor, MessageKey.COMMAND_UNKNOWN_TARGET,
                        Placeholder.unparsed("input", PunishCommands.inputText(unknown.input())));
                yield null;
            }
        };
    }

    /**
     * Whether what {@code --server}, {@code --category} and {@code --scope} name exists;
     * replies when it doesn't. For commands that punish: a punishment in a scope no server
     * has would apply nowhere, and falling back to the default scope would punish elsewhere
     * than asked. Call it before {@link #scope}.
     */
    boolean scopeKnown(final CommandActor actor, final FlagContext flags) {
        final Optional<String> server = flags.getValue(PunishFlags.SERVER);
        if (server.isPresent() && !this.known(actor, unquoted(server.get()), true)) {
            return false;
        }
        final Optional<String> category = flags.getValue(PunishFlags.CATEGORY);
        if (category.isPresent() && !this.known(actor, unquoted(category.get()), false)) {
            return false;
        }
        return switch (flags.<Scope>getValue(PunishFlags.SCOPE).orElse(null)) {
            case ServerScope named -> this.known(actor, named.server(), true);
            case CategoryScope named -> this.known(actor, named.category(), false);
            case GlobalScope global -> true;
            case null -> true;
        };
    }

    private boolean known(final CommandActor actor, final String input, final boolean server) {
        final String name = Validator.normalizeIdentifier(input).orElse(null);
        if (name == null) {
            this.runner.send(actor, MessageKey.COMMAND_SCOPE_INVALID_NAME,
                    Placeholder.unparsed("input", input));
            return false;
        }
        if (!(server ? this.knownServers() : this.knownCategories()).contains(name)) {
            this.runner.send(actor, server ? MessageKey.COMMAND_SCOPE_UNKNOWN_SERVER
                    : MessageKey.COMMAND_SCOPE_UNKNOWN_CATEGORY,
                    Placeholder.unparsed("input", name));
            return false;
        }
        return true;
    }

    // This server's own view (its name, the proxy's backends, scopes.categories) and what
    // the other servers of the network wrote to the registry.
    private Set<String> knownServers() {
        final Set<String> servers = new HashSet<>(this.scopes.knownServers());
        for (final InstanceRepository.Instance instance : this.registry.instances()) {
            Validator.normalizeIdentifier(instance.serverName()).ifPresent(servers::add);
        }
        return servers;
    }

    private Set<String> knownCategories() {
        final Set<String> categories = new HashSet<>(this.scopes.knownCategories());
        for (final InstanceRepository.Instance instance : this.registry.instances()) {
            for (final String category : instance.categories()) {
                Validator.normalizeIdentifier(category).ifPresent(categories::add);
            }
        }
        return categories;
    }

    // A flag's text value arrives with the double quotes it was typed in.
    private static String unquoted(final String value) {
        return QuotedTokens.unquote(value).orElse(value);
    }

    /** Whether {@code -o} comes with {@code -N}: they ask for different things. */
    static boolean overrideConflict(final FlagContext flags) {
        return flags.isPresent(PunishFlags.OVERRIDE) && flags.isPresent(PunishFlags.IF_LONGER);
    }

    /** What the flags name; {@link #scopeKnown} has checked the values. */
    static Optional<Scope> scope(final FlagContext flags) {
        if (flags.isPresent(PunishFlags.GLOBAL)) {
            return Optional.of(GlobalScope.INSTANCE);
        }
        final Optional<Scope> server = flags.<String>getValue(PunishFlags.SERVER)
                .map(PunishSupport::unquoted)
                .flatMap(Validator::normalizeIdentifier)
                .map(ServerScope::of);
        if (server.isPresent()) {
            return server;
        }
        final Optional<Scope> category = flags.<String>getValue(PunishFlags.CATEGORY)
                .map(PunishSupport::unquoted)
                .flatMap(Validator::normalizeIdentifier)
                .map(CategoryScope::of);
        if (category.isPresent()) {
            return category;
        }
        return flags.getValue(PunishFlags.SCOPE);
    }

    static @Nullable Actor issuer(final CommandActor actor, final FlagContext flags) {
        final Optional<String> name = flags.getValue(PunishFlags.SENDER);
        final Optional<UUID> uuid = flags.getValue(PunishFlags.SENDER_UUID);
        if (name.isEmpty()) {
            return uuid.isPresent() ? null : actor.asActor();
        }
        final Operator operator = uuid
                .<Operator>map(id -> PlayerOperator.of(id, name.get()))
                .orElseGet(() -> CustomOperator.of(name.get(), null));
        return Actor.of(operator, CommandActor.SOURCE_CONSOLE);
    }

    /** The asked visibility; empty when no flag asks for one (the default decides then). */
    static Optional<Visibility> visibility(final FlagContext flags) {
        return Optional.ofNullable(flags.isPresent(PunishFlags.QUIET) ? Visibility.QUIET
                : flags.isPresent(PunishFlags.HIDE) ? Visibility.HIDDEN
                : flags.isPresent(PunishFlags.SILENT) ? Visibility.SILENT
                : flags.isPresent(PunishFlags.PUBLIC) ? Visibility.NORMAL
                : null);
    }

    /** Whether {@code --public} comes with another visibility flag. */
    static boolean visibilityConflict(final FlagContext flags) {
        return flags.isPresent(PunishFlags.PUBLIC) && (flags.isPresent(PunishFlags.SILENT)
                || flags.isPresent(PunishFlags.HIDE) || flags.isPresent(PunishFlags.QUIET));
    }

    static PunishOptions options(final FlagContext flags,
            final @Nullable Visibility visibility) {
        return PunishOptions.builder()
                .visibility(visibility)
                .originServer(flags.<String>getValue(PunishFlags.SERVER_ORIGIN).orElse(null))
                .override(flags.isPresent(PunishFlags.OVERRIDE) ? OverridePolicy.REPLACE
                        : flags.isPresent(PunishFlags.IF_LONGER)
                                ? OverridePolicy.REPLACE_IF_LONGER
                                : OverridePolicy.REJECT)
                .enforce(!flags.isPresent(PunishFlags.SKIP))
                .build();
    }

    /** {@code target}: who was named, for the replies that say so. */
    void reply(final CommandActor actor, final PunishResult result,
            final OverridePolicy policy, final String target) {
        switch (result) {
            // The punishment's own type: a template's step may make a /ban a kick.
            case PunishResult.Success success -> this.runner.send(actor, switch (
                    success.punishment().type()) {
                case BAN -> MessageKey.PUNISH_BAN;
                case MUTE -> MessageKey.PUNISH_MUTE;
                case WARN -> MessageKey.PUNISH_WARN;
                case KICK -> MessageKey.PUNISH_KICK;
            }, this.replies.punishment(actor, success.punishment()),
                    this.replaced(actor, success.superseded().orElse(null)),
                    this.shortened(actor, success));
            case PunishResult.Failure failure -> {
                if (failure.conflicting().isPresent()) {
                    this.runner.send(actor, policy == OverridePolicy.REPLACE_IF_LONGER
                                    ? MessageKey.PUNISH_FAILURE_NOT_LONGER
                                    : MessageKey.PUNISH_FAILURE_ALREADY_PUNISHED,
                            this.replies.punishment(actor, failure.conflicting().get()));
                } else {
                    this.runner.send(actor, failureKey(failure.reason()),
                            this.replies.remaining(actor, failure.retryAfter().orElse(null)),
                            Placeholder.unparsed("target", target));
                }
            }
        }
    }

    private TagResolver replaced(final CommandActor actor, final @Nullable Punishment replaced) {
        return Placeholder.component("replaced", replaced == null ? Component.empty()
                : this.runner.render(actor, MessageKey.PUNISH_REPLACED,
                        this.replies.punishment(actor, replaced)));
    }

    // Only the service's own result says so; another implementation's has no note.
    private TagResolver shortened(final CommandActor actor, final PunishResult.Success success) {
        final SakuraPunishResult.Shortened shortened =
                success instanceof SakuraPunishResult.Success own ? own.shortenedOrNull() : null;
        return Placeholder.component("shortened", shortened == null ? Component.empty()
                : this.runner.render(actor, MessageKey.PUNISH_SHORTENED,
                        this.replies.punishment(actor, success.punishment()),
                        this.replies.asked(actor, shortened.askedOrNull())));
    }

    /** Replies to a validation failure of the service; any other failure goes on. */
    @Nullable Void invalidOrRethrow(final CommandActor actor, final Throwable failure) {
        if (Futures.unwrap(failure) instanceof ValidationException e) {
            this.invalid(actor, e);
            return null;
        }
        throw new CompletionException(failure);
    }

    void invalid(final CommandActor actor, final ValidationException e) {
        this.runner.send(actor, MessageKey.COMMAND_INVALID, Placeholder.unparsed("details",
                String.join("; ", e.errors().stream()
                        .map(error -> error.path() + " " + error.message()).toList())));
    }

    void replyFailure(final CommandActor actor, final PunishResult.Failure.Reason reason,
            final String target) {
        this.runner.send(actor, failureKey(reason), this.replies.remaining(actor, null),
                Placeholder.unparsed("target", target));
    }

    private static MessageKey failureKey(final PunishResult.Failure.Reason reason) {
        return switch (reason) {
            // Only reached without a conflicting punishment, so the message has no placeholders.
            case ALREADY_PUNISHED -> MessageKey.PUNISH_FAILURE_ALREADY_PUNISHED_GENERIC;
            case EXEMPT -> MessageKey.PUNISH_FAILURE_EXEMPT;
            case NOT_ONLINE -> MessageKey.PUNISH_FAILURE_NOT_ONLINE;
            case CANCELLED -> MessageKey.PUNISH_FAILURE_CANCELLED;
            case LIMIT_EXCEEDED -> MessageKey.PUNISH_FAILURE_LIMIT_EXCEEDED;
            case COOLDOWN -> MessageKey.PUNISH_FAILURE_COOLDOWN;
            case REASON_REQUIRED -> MessageKey.PUNISH_FAILURE_REASON_REQUIRED;
            case TEMPLATE_REQUIRED -> MessageKey.PUNISH_FAILURE_TEMPLATE_REQUIRED;
            case UNKNOWN_TEMPLATE -> MessageKey.PUNISH_FAILURE_UNKNOWN_TEMPLATE;
            case TEMPLATE_TYPE_MISMATCH -> MessageKey.PUNISH_FAILURE_TEMPLATE_TYPE_MISMATCH;
            case TEMPLATE_VICTIM_MISMATCH ->
                    MessageKey.PUNISH_FAILURE_TEMPLATE_VICTIM_MISMATCH;
            case FORBIDDEN -> MessageKey.PUNISH_FAILURE_FORBIDDEN;
            case TEMPLATE_PROTECTED -> MessageKey.PUNISH_FAILURE_TEMPLATE_PROTECTED;
            case PROTECTED -> MessageKey.PUNISH_FAILURE_PROTECTED;
        };
    }
}
