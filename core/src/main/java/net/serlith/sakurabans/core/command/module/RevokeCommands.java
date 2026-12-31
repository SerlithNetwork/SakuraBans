package net.serlith.sakurabans.core.command.module;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.*;
import net.serlith.sakurabans.api.validation.ValidationException;
import net.serlith.sakurabans.core.command.*;
import net.serlith.sakurabans.core.command.parser.ScopeFilter;
import net.serlith.sakurabans.core.command.parser.TargetParser;
import net.serlith.sakurabans.core.configuration.ConfigService;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.message.Placeholders;
import net.serlith.sakurabans.core.model.ApiValues;
import net.serlith.sakurabans.core.model.ResolvedTarget;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.player.TargetResolver;
import net.serlith.sakurabans.core.punish.SakuraPunishmentService;
import net.serlith.sakurabans.core.scope.SakuraScopeService;
import net.serlith.sakurabans.core.util.Futures;
import org.incendo.cloud.Command;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.parser.flag.FlagContext;
import org.incendo.cloud.permission.Permission;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

public final class RevokeCommands implements CommandModule {

    private record Spec(String name, PunishmentType type, MessageKey description,
            MessageKey success) {
    }

    private static final List<Spec> SPECS = List.of(
            new Spec("unban", PunishmentType.BAN, MessageKey.COMMAND_DESCRIPTION_UNBAN,
                    MessageKey.REVOKE_BAN),
            new Spec("pardon", PunishmentType.BAN, MessageKey.COMMAND_DESCRIPTION_PARDON,
                    MessageKey.REVOKE_BAN),
            new Spec("unmute", PunishmentType.MUTE, MessageKey.COMMAND_DESCRIPTION_UNMUTE,
                    MessageKey.REVOKE_MUTE),
            new Spec("unwarn", PunishmentType.WARN, MessageKey.COMMAND_DESCRIPTION_UNWARN,
                    MessageKey.REVOKE_WARN));

    private final CommandRegistrar registrar;
    private final CommandRunner runner;
    private final Replies replies;
    private final PunishFlags flags;
    private final TargetParser targetParser;
    private final TargetResolver targets;
    private final SakuraPunishmentService punishments;
    private final SakuraScopeService scopes;
    private final ScopeAccess scopeAccess;
    private final ConfigService config;
    private final ConfirmationTracker confirmations;

    public RevokeCommands(final CommandRegistrar registrar, final CommandRunner runner,
            final Replies replies, final PunishFlags flags, final TargetParser targetParser,
            final TargetResolver targets, final SakuraPunishmentService punishments,
            final SakuraScopeService scopes, final ScopeAccess scopeAccess,
            final ConfigService config, final ConfirmationTracker confirmations) {
        this.registrar = registrar;
        this.runner = runner;
        this.replies = replies;
        this.flags = flags;
        this.targetParser = targetParser;
        this.targets = targets;
        this.punishments = punishments;
        this.scopes = scopes;
        this.scopeAccess = scopeAccess;
        this.config = config;
        this.confirmations = confirmations;
    }

    @Override
    public void register(final CommandManager<CommandActor> manager) {
        for (final Spec spec : SPECS) {
            this.registrar.builder(manager, spec.name(), spec.description())
                    .map(builder -> this.build(builder, spec))
                    .ifPresent(manager::command);
        }
    }

    private Command.Builder<CommandActor> build(final Command.Builder<CommandActor> start,
            final Spec spec) {
        final PunishmentType type = spec.type();
        Command.Builder<CommandActor> builder = start
                .permission(Permission.anyOf(Permission.of(Permissions.revoke(type)),
                        Permission.of(Permissions.revokeOwn(type))))
                .required("target", this.targetParser.descriptor());
        if (!type.stacks()) {
            builder = builder.flag(this.flags.chain(type));
        }
        return builder
                .flag(this.flags.silent(type))
                .flag(this.flags.publicFlag(type))
                .flag(this.flags.hide(type))
                .flag(this.flags.quiet(type))
                .flag(this.flags.scopeFilter())
                .flag(this.flags.voidFlag())
                .flag(this.flags.delete(type))
                .flag(this.flags.confirm())
                // Last: it takes the rest of the line.
                .flag(this.flags.reason())
                .futureHandler(context -> this.runner.run(context.sender(),
                        () -> this.execute(context, spec)));
    }

    private CompletableFuture<?> execute(final CommandContext<CommandActor> context,
            final Spec spec) {
        final CommandActor actor = context.sender();
        final FlagContext flags = context.flags();
        // No --scope and --scope all both mean every scope.
        final Scope scope = flags.<ScopeFilter>getValue(PunishFlags.SCOPE)
                .flatMap(ScopeFilter::scope).orElse(null);
        if (PunishSupport.visibilityConflict(flags)) {
            this.runner.send(actor, MessageKey.COMMAND_VISIBILITY_CONFLICT);
            return CompletableFuture.completedFuture(null);
        }
        final Visibility visibility = PunishSupport.visibility(flags).orElse(null);
        final String reason = flags.<String>getValue(PunishFlags.REASON).map(String::strip)
                .filter(text -> !text.isEmpty()).orElse(null);
        final boolean ownOnly = !actor.hasPermission(Permissions.revoke(spec.type()));
        final boolean voiding = flags.isPresent(PunishFlags.VOID);
        final boolean deleting = flags.isPresent(PunishFlags.DELETE);
        if (voiding && deleting) {
            this.runner.send(actor, MessageKey.REVOKE_FAILURE_DELETE_CONFLICT);
            return CompletableFuture.completedFuture(null);
        }
        if (voiding && !actor.hasPermission(Permissions.voidPunishment(spec.type()))) {
            this.runner.send(actor, MessageKey.ERROR_NO_PERMISSION);
            return CompletableFuture.completedFuture(null);
        }
        final RevocationRequest.Builder template;
        try {
            // Validates the reason now; the target is replaced per punishment below.
            template = RevocationRequest.builder(RevocationTarget.ById.of(1), actor.asActor())
                    .reason(reason).visibility(visibility).ownOnly(ownOnly);
            template.build();
        } catch (final ValidationException e) {
            this.runner.send(actor, MessageKey.COMMAND_INVALID,
                    Placeholder.unparsed("details", e.getMessage()));
            return CompletableFuture.completedFuture(null);
        }
        if (scope != null && !this.scopeAccess.mayUse(actor, scope)) {
            this.runner.send(actor, MessageKey.REVOKE_FAILURE_SCOPE_NO_PERMISSION,
                    Placeholder.unparsed("scopes", this.scopes.format(scope)));
            return CompletableFuture.completedFuture(null);
        }
        return this.targets.resolve(context.get("target"))
                .thenCompose(target -> this.revocationTargets(actor, spec.type(), target, scope,
                        this.chained(flags, spec.type())))
                .thenCompose(found -> found
                        .flatMap(value -> this.permitted(actor, value))
                        .map(value -> {
                            if (deleting) {
                                return this.deleteAll(actor, spec, value,
                                        flags.isPresent(PunishFlags.CONFIRM));
                            }
                            return voiding
                                    ? this.voidAll(actor, value, reason, ownOnly)
                                    : this.revokeAll(actor, spec, value, reason, visibility,
                                            ownOnly);
                        })
                        .orElseGet(() -> CompletableFuture.completedFuture(null))
                );
    }

    private record Found(List<Punishment> punishments, String name, List<Scope> skipped) {
    }

    /** Whether a player's address punishments on the addresses recorded for it go too. */
    private boolean chained(final FlagContext flags, final PunishmentType type) {
        return !type.stacks() && (flags.isPresent(PunishFlags.CHAIN)
                || this.config.settings().enforcement().chainUnban());
    }

    private CompletableFuture<Optional<Found>> revocationTargets(
            final CommandActor actor, final PunishmentType type, final ResolvedTarget target,
            final @Nullable Scope scope, final boolean chained) {
        return switch (target) {
            case ResolvedTarget.PunishmentId id -> this.punishments.byId(id.id())
                    .thenApply(found -> {
                        if (found.isEmpty()) {
                            this.runner.send(actor, MessageKey.REVOKE_FAILURE_NOT_FOUND);
                            return Optional.empty();
                        }
                        if (found.get().type() != type) {
                            this.runner.send(actor, MessageKey.REVOKE_FAILURE_WRONG_TYPE,
                                    this.replies.punishment(actor, found.get()));
                            return Optional.empty();
                        }
                        return Optional.of(new Found(List.of(found.get()),
                                "#" + found.get().displayId(), List.of()));
                    });
            case ResolvedTarget.Player player -> this.active(actor, PunishmentQuery.builder()
                    .applicableTo(PunishmentQuery.Applicability.of(player.uuid(), null,
                            chained ? AddressStrictness.NORMAL : AddressStrictness.LENIENT)),
                    type, scope,
                    PunishCommands.displayName(player));
            case ResolvedTarget.Address address -> this.active(actor, PunishmentQuery.builder()
                    .victim(AddressVictim.of(address.address())), type, scope,
                    this.replies.victim(actor, AddressVictim.of(address.address())));
            case ResolvedTarget.Range range -> this.active(actor, PunishmentQuery.builder()
                    .victim(range.range()), type, scope,
                    this.replies.victim(actor, range.range()));
            case ResolvedTarget.Unknown unknown -> {
                this.runner.send(actor, MessageKey.COMMAND_UNKNOWN_TARGET,
                        Placeholder.unparsed("input", PunishCommands.inputText(unknown.input())));
                yield CompletableFuture.completedFuture(Optional.empty());
            }
        };
    }

    private CompletableFuture<Optional<Found>> active(final CommandActor actor,
            final PunishmentQuery.Builder query, final PunishmentType type,
            final @Nullable Scope scope, final String name) {
        return this.punishments.query(query
                        .types(type)
                        .scope(scope)
                        .activeOnly(true)
                        .order(PunishmentQuery.Order.NEWEST_FIRST)
                        // A warning is removed one at a time, the newest first.
                        .pageSize(type.stacks() ? 1 : PunishmentQuery.MAX_PAGE_SIZE)
                        .build())
                .thenApply(page -> {
                    if (page.items().isEmpty()) {
                        this.runner.send(actor, MessageKey.REVOKE_FAILURE_NOT_FOUND);
                        return Optional.empty();
                    }
                    return Optional.of(new Found(page.items(), name, List.of()));
                });
    }

    private Optional<Found> permitted(final CommandActor actor, final Found found) {
        final List<Punishment> allowed = new ArrayList<>();
        final Set<Scope> skipped = new LinkedHashSet<>();
        for (final Punishment punishment : found.punishments()) {
            if (this.scopeAccess.mayUse(actor, punishment.scope())) {
                allowed.add(punishment);
            } else {
                skipped.add(punishment.scope());
            }
        }
        if (allowed.isEmpty()) {
            this.runner.send(actor, MessageKey.REVOKE_FAILURE_SCOPE_NO_PERMISSION,
                    Placeholder.unparsed("scopes", this.formatAll(skipped)));
            return Optional.empty();
        }
        return Optional.of(new Found(List.copyOf(allowed), found.name(), List.copyOf(skipped)));
    }

    private String formatAll(final Collection<Scope> scopes) {
        return scopes.stream().map(this.scopes::format).collect(Collectors.joining(", "));
    }

    private CompletableFuture<Void> revokeAll(final CommandActor actor, final Spec spec,
            final Found found, final @Nullable String reason,
            final @Nullable Visibility visibility, final boolean ownOnly) {
        final List<CompletableFuture<RevokeResult>> results = found.punishments().stream()
                .map(punishment -> this.punishments.revoke(RevocationRequest.builder(
                                RevocationTarget.ById.of(punishment.id()), actor.asActor())
                        .reason(reason).visibility(visibility).ownOnly(ownOnly).build()))
                .toList();
        return Futures.allOf(results).thenAccept(all -> {
            final List<Punishment> revoked = new ArrayList<>();
            RevokeResult.Failure firstFailure = null;
            for (final RevokeResult result : all) {
                switch (result) {
                    case RevokeResult.Success success -> revoked.addAll(success.revoked());
                    case RevokeResult.Failure failure -> {
                        if (firstFailure == null) {
                            firstFailure = failure;
                        }
                    }
                }
            }
            if (revoked.isEmpty()) {
                this.runner.send(actor, failureKey(firstFailure == null
                        ? RevokeResult.Failure.Reason.NOT_FOUND
                        : firstFailure.reason()));
                return;
            }
            // One reason for all of them: the command's.
            this.runner.send(actor, spec.success(),
                    Placeholder.unparsed("target", found.name()),
                    Placeholder.unparsed("count", Integer.toString(revoked.size())),
                    Placeholder.component(Placeholders.REVOKE_REASON_SUFFIX_TAG, reason == null
                            ? Component.empty()
                            : this.runner.render(actor, MessageKey.REVOKE_REASON_SUFFIX,
                                    Placeholder.unparsed("revoke_reason", reason))));
            if (!found.skipped().isEmpty()) {
                this.runner.send(actor, MessageKey.REVOKE_SKIPPED_SCOPES,
                        Placeholder.unparsed("scopes", this.formatAll(found.skipped())));
            }
        });
    }

    private CompletableFuture<Void> voidAll(final CommandActor actor, final Found found,
            final @Nullable String reason, final boolean ownOnly) {
        final Actor issuer = actor.asActor();
        final List<Punishment> candidates = ownOnly
                ? found.punishments().stream().filter(punishment -> ApiValues.sameOperator(
                        punishment.operator(), issuer.operator())).toList()
                : found.punishments();
        if (candidates.isEmpty()) {
            this.runner.send(actor, MessageKey.REVOKE_FAILURE_NOT_OWN);
            return CompletableFuture.completedFuture(null);
        }
        final List<CompletableFuture<VoidResult>> results = candidates.stream()
                .map(punishment -> this.punishments.voidPunishment(punishment.id(), issuer,
                        reason))
                .toList();
        return Futures.allOf(results).thenAccept(all -> {
            boolean voided = false;
            Punishment failed = null;
            VoidResult.Failure firstFailure = null;
            for (int i = 0; i < all.size(); i++) {
                switch (all.get(i)) {
                    case VoidResult.Success success -> {
                        voided = true;
                        this.runner.send(actor, MessageKey.VOID_DONE,
                                this.replies.punishment(actor, success.punishment()));
                    }
                    case VoidResult.Failure failure -> {
                        if (firstFailure == null) {
                            firstFailure = failure;
                            failed = candidates.get(i);
                        }
                    }
                }
            }
            if (!voided && firstFailure != null && failed != null) {
                this.runner.send(actor, voidFailureKey(firstFailure.reason()),
                        this.replies.punishment(actor, failed));
                return;
            }
            if (!found.skipped().isEmpty()) {
                this.runner.send(actor, MessageKey.REVOKE_SKIPPED_SCOPES,
                        Placeholder.unparsed("scopes", this.formatAll(found.skipped())));
            }
        });
    }

    /** {@code --delete}: what the command would have lifted is deleted, once confirmed. */
    private CompletableFuture<Void> deleteAll(final CommandActor actor, final Spec spec,
            final Found found, final boolean confirmed) {
        final Actor issuer = actor.asActor();
        final List<Punishment> candidates = actor.hasPermission(Permissions.delete(spec.type()))
                ? found.punishments()
                : found.punishments().stream().filter(punishment -> ApiValues.sameOperator(
                        punishment.operator(), issuer.operator())).toList();
        if (candidates.isEmpty()) {
            this.runner.send(actor, MessageKey.REVOKE_FAILURE_NOT_OWN);
            return CompletableFuture.completedFuture(null);
        }
        // Confirms these punishments: a different set asks again.
        final String command = spec.name() + " --delete " + candidates.stream()
                .map(punishment -> Long.toString(punishment.id()))
                .collect(Collectors.joining(","));
        if (!confirmed || !this.confirmations.confirm(actor.name(), command)) {
            this.confirmations.request(actor.name(), command);
            this.runner.send(actor, MessageKey.REVOKE_DELETE_CONFIRM,
                    Placeholder.unparsed("target", found.name()),
                    Placeholder.unparsed("count", Integer.toString(candidates.size())));
            return CompletableFuture.completedFuture(null);
        }
        final List<CompletableFuture<ExpungeResult>> results = candidates.stream()
                .map(punishment -> this.punishments.expunge(punishment.id(), issuer))
                .toList();
        return Futures.allOf(results).thenAccept(all -> {
            int deleted = 0;
            ExpungeResult.Failure firstFailure = null;
            for (final ExpungeResult result : all) {
                switch (result) {
                    case ExpungeResult.Success success -> deleted++;
                    case ExpungeResult.Failure failure -> {
                        if (firstFailure == null) {
                            firstFailure = failure;
                        }
                    }
                }
            }
            if (deleted == 0 && firstFailure != null) {
                this.runner.send(actor, switch (firstFailure.reason()) {
                    case NOT_FOUND -> MessageKey.REVOKE_FAILURE_NOT_FOUND;
                    case EXEMPT -> MessageKey.REVOKE_FAILURE_EXEMPT;
                    case CANCELLED -> MessageKey.REVOKE_FAILURE_CANCELLED;
                    case FORBIDDEN -> MessageKey.REVOKE_FAILURE_FORBIDDEN;
                    case TEMPLATE_PROTECTED -> MessageKey.REVOKE_FAILURE_TEMPLATE_PROTECTED;
                });
                return;
            }
            this.runner.send(actor, MessageKey.REVOKE_DELETE_DONE,
                    Placeholder.unparsed("target", found.name()),
                    Placeholder.unparsed("count", Integer.toString(deleted)));
            if (!found.skipped().isEmpty()) {
                this.runner.send(actor, MessageKey.REVOKE_SKIPPED_SCOPES,
                        Placeholder.unparsed("scopes", this.formatAll(found.skipped())));
            }
        });
    }

    private static MessageKey voidFailureKey(final VoidResult.Failure.Reason reason) {
        return switch (reason) {
            case NOT_FOUND -> MessageKey.EDIT_FAILURE_NOT_FOUND;
            case ALREADY_VOIDED -> MessageKey.EDIT_FAILURE_ALREADY_VOIDED;
            case EXEMPT -> MessageKey.EDIT_FAILURE_EXEMPT;
            case CANCELLED -> MessageKey.EDIT_FAILURE_CANCELLED;
            case FORBIDDEN -> MessageKey.EDIT_FAILURE_FORBIDDEN;
            case TEMPLATE_PROTECTED -> MessageKey.EDIT_FAILURE_TEMPLATE_PROTECTED;
        };
    }

    private static MessageKey failureKey(final RevokeResult.Failure.Reason reason) {
        return switch (reason) {
            case NOT_FOUND -> MessageKey.REVOKE_FAILURE_NOT_FOUND;
            case NOT_OWN -> MessageKey.REVOKE_FAILURE_NOT_OWN;
            case EXEMPT -> MessageKey.REVOKE_FAILURE_EXEMPT;
            case CANCELLED -> MessageKey.REVOKE_FAILURE_CANCELLED;
            case REASON_REQUIRED -> MessageKey.REVOKE_FAILURE_REASON_REQUIRED;
            case FORBIDDEN -> MessageKey.REVOKE_FAILURE_FORBIDDEN;
            case TEMPLATE_PROTECTED -> MessageKey.REVOKE_FAILURE_TEMPLATE_PROTECTED;
        };
    }
}
