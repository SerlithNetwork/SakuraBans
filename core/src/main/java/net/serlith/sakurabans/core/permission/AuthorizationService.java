package net.serlith.sakurabans.core.permission;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.core.configuration.ConfigService;
import net.serlith.sakurabans.core.configuration.settings.Settings;
import net.serlith.sakurabans.core.model.ApiValues;
import net.serlith.sakurabans.core.storage.repository.PunishmentRepository;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

public final class AuthorizationService {

    private final PermissionService permissions;
    private final ExemptionService exemption;
    private final PunishmentRepository punishments;
    private final ConfigService config;
    private final TemplateGuard templates;

    public AuthorizationService(final PermissionService permissions,
            final ExemptionService exemption, final PunishmentRepository punishments,
            final ConfigService config, final TemplateGuard templates) {
        this.permissions = permissions;
        this.exemption = exemption;
        this.punishments = punishments;
        this.config = config;
        this.templates = templates;
    }

    /**
     * Whether the actor may do this. A player actor (or a custom operator with a UUID) who is
     * online is checked with their live permissions; one who isn't, with the offline
     * permissions (LuckPerms), and is denied without them. The console and a custom
     * operator without a UUID pass every permission check.
     */
    public CompletableFuture<Decision> check(final Actor actor, final Action action) {
        return switch (action) {
            case Action.Punish punish -> this.punish(actor, punish);
            case Action.ApplyLadder ladder -> this.ladder(actor, ladder);
            case Action.ChangePunishment change -> this.change(actor, change);
            case Action.Manage manage -> this.all(actor, switch (manage.area()) {
                case TEMPLATES -> Permissions.ADMIN_TEMPLATES;
                case SETTINGS -> Permissions.ADMIN_SETTINGS;
                case MESSAGES -> Permissions.ADMIN_MESSAGES;
                case ROLLBACK -> Permissions.ADMIN_STAFFROLLBACK;
            });
        };
    }

    private CompletableFuture<Decision> punish(final Actor actor, final Action.Punish punish) {
        final PunishmentType type = punish.type();
        CompletableFuture<Decision> decision = this.all(actor, Permissions.punish(type));
        // Only bans and mutes have a temporary node.
        if (punish.temporary() && (type == PunishmentType.BAN || type == PunishmentType.MUTE)) {
            decision = decision.thenCompose(plain -> plain.allowed()
                    ? CompletableFuture.completedFuture(plain)
                    : this.all(actor, Permissions.temporary(type)));
        }
        final String template = punish.requiredTemplate();
        if (template != null) {
            decision = decision.thenCompose(typed -> typed.allowed()
                    ? this.all(actor, Permissions.template(template))
                    : CompletableFuture.completedFuture(typed));
        }
        return decision.thenCompose(first -> punish.scopeFromTemplate()
                ? CompletableFuture.completedFuture(first)
                : this.scoped(actor, first, punish.scope()));
    }

    private CompletableFuture<Decision> ladder(final Actor actor,
            final Action.ApplyLadder ladder) {
        final CompletableFuture<Decision> decision = ladder.permissionRequired()
                ? this.all(actor, Permissions.PUNISH, Permissions.template(ladder.ladder()))
                : this.all(actor, Permissions.PUNISH);
        return decision.thenCompose(first -> ladder.scopeFromTemplate()
                ? CompletableFuture.completedFuture(first)
                : this.scoped(actor, first, ladder.scope()));
    }

    private CompletableFuture<Decision> scoped(final Actor actor, final Decision decision,
            final @Nullable Scope scope) {
        if (!decision.allowed() || !this.config.settings().scopes().requirePermissions()) {
            return CompletableFuture.completedFuture(decision);
        }
        return this.all(actor, scope == null ? Permissions.SCOPE_DEFAULT : scopeNode(scope));
    }

    private CompletableFuture<Decision> change(final Actor actor,
            final Action.ChangePunishment change) {
        return this.punishments.byId(change.id()).thenCompose(found -> {
            if (found.isEmpty()) {
                // The change itself reports NOT_FOUND.
                return CompletableFuture.completedFuture(Decision.ALLOWED);
            }
            final Punishment punishment = found.get();
            final PunishmentType type = punishment.type();
            final boolean own = ApiValues.sameOperator(punishment.operator(), actor.operator());
            final CompletableFuture<Decision> allowed = switch (change.operation()) {
                case REVOKE -> this.any(actor, own, Permissions.revoke(type),
                        Permissions.revokeOwn(type));
                case EDIT, EVIDENCE -> this.any(actor, own, Permissions.edit(type),
                        Permissions.editOwn(type));
                case VOID -> this.all(actor, Permissions.voidPunishment(type));
                case EXPUNGE -> this.any(actor, own, Permissions.delete(type),
                        Permissions.deleteOwn(type));
            };
            return allowed.thenCompose(decision -> decision.allowed()
                    ? this.protection(actor, punishment)
                    : CompletableFuture.completedFuture(decision));
        });
    }

    /**
     * What protects an existing punishment from the actor, whatever they do to it: its
     * issuer's exemption, the console as its issuer, its template's node.
     */
    private CompletableFuture<Decision> protection(final Actor actor,
            final Punishment punishment) {
        return this.protectedIssuer(actor, punishment)
                .thenCompose(decision -> decision.allowed()
                        ? this.protectedConsole(actor, punishment)
                        : CompletableFuture.completedFuture(decision))
                .thenCompose(decision -> decision.allowed()
                        ? this.templateNode(actor, punishment)
                        : CompletableFuture.completedFuture(decision));
    }

    /** Whether a punish with an override policy may end {@code existing}. */
    public CompletableFuture<Decision> replace(final Actor actor, final Punishment existing) {
        return this.protection(actor, existing);
    }

    private CompletableFuture<Decision> protectedConsole(final Actor actor,
            final Punishment punishment) {
        if (!this.config.settings().exemption().protectConsolePunishments()
                || !(punishment.operator() instanceof ConsoleOperator)) {
            return CompletableFuture.completedFuture(Decision.ALLOWED);
        }
        return this.all(actor, Permissions.CONSOLE_OVERRIDE).thenApply(decision ->
                decision.allowed() ? decision : Decision.EXEMPT);
    }

    private CompletableFuture<Decision> templateNode(final Actor actor,
            final Punishment punishment) {
        final Optional<String> guarded = punishment.template().flatMap(this.templates::guarding);
        if (guarded.isEmpty()) {
            return CompletableFuture.completedFuture(Decision.ALLOWED);
        }
        return this.all(actor, Permissions.template(guarded.get())).thenApply(decision ->
                decision.allowed() ? decision : Decision.TEMPLATE_PROTECTED);
    }

    /**
     * Which existing punishments a punish with an override policy may end without asking
     * further: those nothing can protect from the actor, and those whose template's node the
     * actor has. Decided before the insert, so the transaction asks only the cache. For one
     * this refuses, {@link #replace} gives the answer.
     */
    public CompletableFuture<Predicate<Punishment>> replaceable(final Actor actor) {
        final Settings.Exemption exemption = this.config.settings().exemption();
        final Predicate<Punishment> unprotected = punishment -> switch (punishment.operator()) {
            case ConsoleOperator console -> !exemption.protectConsolePunishments();
            case PlayerOperator issuer -> !exemption.protectsEdits()
                    || ApiValues.sameOperator(issuer, actor.operator());
            case CustomOperator custom -> true;
        };
        return this.templateReplaceable(actor).thenApply(unprotected::and);
    }

    private CompletableFuture<Predicate<Punishment>> templateReplaceable(final Actor actor) {
        final Set<String> guarded = this.templates.guardedNames();
        if (guarded.isEmpty()) {
            return CompletableFuture.completedFuture(punishment -> true);
        }
        final List<String> names = List.copyOf(guarded);
        final List<CompletableFuture<Boolean>> checks = new ArrayList<>();
        for (final String name : names) {
            checks.add(this.permissions.hasAll(actor, List.of(Permissions.template(name))));
        }
        return CompletableFuture.allOf(checks.toArray(CompletableFuture[]::new))
                .thenApply(ignored -> {
                    final Set<String> allowed = new HashSet<>();
                    for (int i = 0; i < names.size(); i++) {
                        if (checks.get(i).join()) {
                            allowed.add(names.get(i));
                        }
                    }
                    return punishment -> punishment.template()
                            .flatMap(this.templates::guarding)
                            .map(allowed::contains)
                            .orElse(true);
                });
    }

    private CompletableFuture<Decision> protectedIssuer(final Actor actor,
            final Punishment punishment) {
        if (!this.config.settings().exemption().protectsEdits()
                || !(punishment.operator() instanceof PlayerOperator issuer)) {
            return CompletableFuture.completedFuture(Decision.ALLOWED);
        }
        return this.exemption.isExempt(actor, issuer.uuid(), punishment.type())
                .thenApply(exempt -> exempt ? Decision.EXEMPT : Decision.ALLOWED);
    }

    private CompletableFuture<Decision> any(final Actor actor, final boolean own,
            final String full, final String ownNode) {
        return this.all(actor, full).thenCompose(decision -> decision.allowed() || !own
                ? CompletableFuture.completedFuture(decision)
                : this.all(actor, ownNode));
    }

    private CompletableFuture<Decision> all(final Actor actor, final String... nodes) {
        return this.permissions.hasAll(actor, List.of(nodes))
                .thenApply(allowed -> allowed ? Decision.ALLOWED : Decision.NO_PERMISSION);
    }

    private static String scopeNode(final Scope scope) {
        return switch (scope) {
            case GlobalScope global -> Permissions.SCOPE_GLOBAL;
            case ServerScope server -> Permissions.scopeServer(server.server());
            case CategoryScope category -> Permissions.scopeCategory(category.category());
        };
    }
}
