package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.api.template.TemplateDuration;
import net.serlith.sakurabans.api.template.TemplateStep;
import net.serlith.sakurabans.api.template.TemplateType;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.TemplateBuilder;
import net.serlith.sakurabans.core.permission.Permissions;
import org.assertj.core.api.Assertions;
import org.incendo.cloud.suggestion.Suggestion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

/** Scope rules of the commands, with {@code scopes.require-permissions} on. */
class ScopeCommandsTest extends CommandTest {

    private static final String BAN = Permissions.punish(PunishmentType.BAN);
    private static final String UNBAN = Permissions.revoke(PunishmentType.BAN);

    @Override
    protected String configYaml() {
        return "scopes:\n  require-permissions: true\n  categories:\n    pvp: [kitpvp]\n";
    }

    @BeforeEach
    void steve() {
        this.known(STEVE, "Steve");
        this.network("survival", "creative");
    }

    private List<Punishment> active() {
        return this.service.query(PunishmentQuery.builder().types(PunishmentType.BAN)
                .activeOnly(true).build()).join().items();
    }

    @Test
    void punishingWithoutScopeNeedsTheDefaultPermission() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod", BAN);
        this.run(mod, "ban Steve -r griefing");
        this.saidLast(mod, MessageKey.COMMAND_SCOPE_DEFAULT_NO_PERMISSION);
        Assertions.assertThat(this.active()).isEmpty();

        final FakeCommandActor trusted =
                FakeCommandActor.player(MOD, "Mod", BAN, Permissions.SCOPE_DEFAULT);
        this.run(trusted, "ban Steve -r griefing");
        Assertions.assertThat(this.active()).singleElement()
                .extracting(Punishment::scope).isEqualTo(GlobalScope.INSTANCE);
    }

    @Test
    void punishingInScopeNeedsItsPermission() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod", BAN,
                Permissions.scopeServer("survival"));

        this.run(mod, "ban Steve --server creative -r griefing");
        this.saidLast(mod, MessageKey.COMMAND_SCOPE_NO_PERMISSION, "scope", "server:creative");
        this.run(mod, "ban Steve -g -r griefing");
        this.saidLast(mod, MessageKey.COMMAND_SCOPE_NO_PERMISSION, "scope", "global");

        this.run(mod, "ban Steve --server survival -r griefing");
        Assertions.assertThat(this.active()).singleElement()
                .extracting(Punishment::scope).isEqualTo(ServerScope.of("survival"));
    }

    @Test
    void scopesFixedByTemplatesNeedNoScopePermission() {
        this.templates.create(TemplateBuilder.preset("elimination", PunishmentType.BAN)
                .reason("Out of hearts").scope(CategoryScope.of("pvp")).build(), CONSOLE)
                .join();
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod", BAN);

        this.run(mod, "ban Steve -t elimination");
        Assertions.assertThat(this.active()).singleElement()
                .extracting(Punishment::scope).isEqualTo(CategoryScope.of("pvp"));

        // Another scope on the command is the sender's choice: it needs its node.
        this.run(mod, "ban Steve -t elimination -g");
        this.saidLast(mod, MessageKey.COMMAND_SCOPE_NO_PERMISSION, "scope", "global");
        Assertions.assertThat(this.active()).hasSize(1);

        mod.grant(Permissions.SCOPE_GLOBAL);
        this.run(mod, "ban Steve -t elimination -g");
        Assertions.assertThat(this.active()).extracting(Punishment::scope)
                .containsExactlyInAnyOrder(GlobalScope.INSTANCE, CategoryScope.of("pvp"));
    }

    @Test
    void templatesWithoutScopeStillNeedTheDefaultPermission() {
        this.templates.create(TemplateBuilder.preset("hacking", PunishmentType.BAN)
                .reason("Hacking").build(), CONSOLE).join();
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod", BAN);

        this.run(mod, "ban Steve -t hacking");

        this.saidLast(mod, MessageKey.COMMAND_SCOPE_DEFAULT_NO_PERMISSION);
        Assertions.assertThat(this.active()).isEmpty();
    }

    @Test
    void laddersWithFixedScopeNeedNoScopePermission() {
        this.templates.create(TemplateBuilder.ladder("toxicity").reason("Toxic")
                .scope(CategoryScope.of("pvp"))
                .steps(List.of(TemplateStep.of(TemplateType.BAN,
                        TemplateDuration.fixed(Duration.ofDays(1))))).build(), CONSOLE).join();
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod", Permissions.PUNISH);

        this.run(mod, "punish Steve toxicity --server survival");
        this.saidLast(mod, MessageKey.COMMAND_SCOPE_NO_PERMISSION, "scope", "server:survival");
        Assertions.assertThat(this.active()).isEmpty();

        this.run(mod, "punish Steve toxicity");
        Assertions.assertThat(this.active()).singleElement()
                .extracting(Punishment::scope).isEqualTo(CategoryScope.of("pvp"));
    }

    @Test
    void revocationsLeaveScopesTheSenderCantUse() {
        this.run(this.console, "ban Steve -g -r one");
        this.run(this.console, "ban Steve --server survival -r two");
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod", UNBAN,
                Permissions.scopeServer("survival"));

        this.run(mod, "unban Steve");

        this.said(mod, MessageKey.REVOKE_BAN, "target", "Steve", "count", 1);
        this.saidLast(mod, MessageKey.REVOKE_SKIPPED_SCOPES, "scopes", "global");
        Assertions.assertThat(this.active()).singleElement()
                .extracting(Punishment::scope).isEqualTo(GlobalScope.INSTANCE);

        this.run(mod, "unban Steve");
        this.saidLast(mod, MessageKey.REVOKE_FAILURE_SCOPE_NO_PERMISSION, "scopes", "global");
        this.run(mod, "unban Steve --scope global");
        this.saidLast(mod, MessageKey.REVOKE_FAILURE_SCOPE_NO_PERMISSION, "scopes", "global");
        Assertions.assertThat(this.active()).hasSize(1);
    }

    @Test
    void scopeAllIsForRevocationsOnly() {
        this.run(this.console, "ban Steve -g -r one");
        this.run(this.console, "ban Steve --server survival -r two");

        this.run(this.console, "ban Steve --scope all -r three");
        Assertions.assertThat(this.console.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_SAKURABANS_SCOPE));

        this.run(this.console, "unban Steve --scope server:survival");
        Assertions.assertThat(this.active()).singleElement()
                .extracting(Punishment::scope).isEqualTo(GlobalScope.INSTANCE);
        this.run(this.console, "ban Steve --server survival -r two");

        this.run(this.console, "unban Steve --scope all");
        Assertions.assertThat(this.active()).isEmpty();
        this.saidLast(this.console, MessageKey.REVOKE_BAN, "target", "Steve", "count", 2);
    }

    @Test
    void scopeFlagsSuggestKnownServersAndCategories() {
        Assertions.assertThat(this.suggest("ban Steve -d 7d --server "))
                .contains("kitpvp");
        Assertions.assertThat(this.suggest("ban Steve --category "))
                .contains("pvp");
        Assertions.assertThat(this.suggest("ban Steve -s --scope "))
                .contains("global", "local", "server:lobby", "server:kitpvp", "category:pvp")
                .doesNotContain("all");
        Assertions.assertThat(this.suggest("unban Steve --scope "))
                .contains("all", "server:kitpvp");
    }

    private List<String> suggest(final String input) {
        return this.manager.suggestionFactory().suggestImmediately(this.console, input).list()
                .stream().map(Suggestion::suggestion).toList();
    }
}
