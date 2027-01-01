package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.AddressVictim;
import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.model.Victim;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.LadderRequest;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.template.TemplateDuration;
import net.serlith.sakurabans.api.template.TemplateStep;
import net.serlith.sakurabans.api.template.TemplateType;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.AdminResult;
import net.serlith.sakurabans.core.model.AuditAction;
import net.serlith.sakurabans.core.model.AuditEntry;
import net.serlith.sakurabans.core.model.SubjectType;
import net.serlith.sakurabans.core.model.TemplateBuilder;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.repository.AuditRepository;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

/**
 * {@code /sb templates reset <player|address> [template]} deletes what each ladder counts
 * for the target, alts and addresses included for an {@code address-shared} ladder.
 */
class TemplateResetTest extends CommandTest {

    @BeforeEach
    void templates() {
        // Steve and Alex share an address.
        this.known(STEVE, "Steve");
        this.known(ALEX, "Alex");
        final List<TemplateStep> warnings = List.of(
                TemplateStep.of(TemplateType.WARN, TemplateDuration.open()),
                TemplateStep.of(TemplateType.WARN, TemplateDuration.open()),
                TemplateStep.of(TemplateType.WARN, TemplateDuration.open()),
                TemplateStep.of(TemplateType.WARN, TemplateDuration.open()),
                TemplateStep.of(TemplateType.WARN, TemplateDuration.open()));
        this.templates.create(TemplateBuilder.ladder("chat").reason("Chat").steps(warnings)
                .addressShared(true).groups(Map.of("talk", 1)).build(), CONSOLE).join();
        this.templates.create(TemplateBuilder.preset("caps", PunishmentType.WARN)
                .reason("Caps").groups(Map.of("talk", 1)).build(), CONSOLE).join();
        this.templates.create(TemplateBuilder.ladder("grief").reason("Grief").steps(warnings)
                .build(), CONSOLE).join();
    }

    private void apply(final String ladder, final Victim victim) {
        this.service.applyLadder(LadderRequest.builder(ladder, victim, CONSOLE).build(),
                PunishOptions.defaults()).join();
    }

    private int next(final String ladder, final Victim victim) {
        return this.templates.nextStep(ladder, victim).join().orElseThrow();
    }

    private int uses() {
        return this.read(dsl -> dsl.fetchCount(SakuraTables.TEMPLATE_USES));
    }

    private List<AuditEntry> resets(final SubjectType type, final String subject) {
        return new AuditRepository(this.storage).about(type, subject, 10).join().stream()
                .filter(entry -> entry.action() == AuditAction.RESET).toList();
    }

    @Test
    void anAddressSharedLadderStartsOverAcrossAltsAndAddresses() {
        final PlayerVictim steve = PlayerVictim.of(STEVE);
        final PlayerVictim alex = PlayerVictim.of(ALEX);
        this.apply("chat", steve);
        this.apply("chat", steve);
        this.apply("chat", alex);
        this.apply("chat", AddressVictim.of(this.home));
        this.apply("grief", alex);
        Assertions.assertThat(this.next("chat", steve)).isEqualTo(4);

        this.run(this.console, "sakurabans templates reset Steve chat");
        this.saidLast(this.console, MessageKey.TEMPLATES_RESET_CONFIRM, "count", 4, "what",
                "chat", "victims", 3);
        Assertions.assertThat(this.uses()).isEqualTo(5);
        this.run(this.console, "sakurabans templates reset Steve chat --confirm");
        this.saidLast(this.console, MessageKey.TEMPLATES_RESET_DONE, "count", 4, "what", "chat",
                "victims", 3, "target", "Steve");

        Assertions.assertThat(this.next("chat", steve)).isZero();
        Assertions.assertThat(this.next("chat", alex)).isZero();
        Assertions.assertThat(this.next("grief", alex)).as("not shared, not named").isOne();
        Assertions.assertThat(this.resets(SubjectType.PLAYER, STEVE.toString()))
                .singleElement().satisfies(entry -> Assertions.assertThat(entry.oldValue())
                        .isEqualTo("template uses of chat: 4 of 3 victims"));
    }

    @Test
    void theConsoleResetsLaddersForEveryone() {
        final PlayerVictim steve = PlayerVictim.of(STEVE);
        final PlayerVictim alex = PlayerVictim.of(ALEX);
        this.apply("chat", steve);
        this.apply("chat", alex);
        this.apply("grief", alex);
        this.service.punish(DraftPunishment.builder(
                PunishmentType.WARN, steve, CONSOLE).template("caps").build(),
                PunishOptions.defaults()).join();

        this.run(this.console, "sakurabans templates reset * chat");
        // The ladder's uses and its group mate's, on both players.
        this.saidLast(this.console, MessageKey.TEMPLATES_RESET_EVERYONE_CONFIRM, "count", 3,
                "what", "chat", "victims", 2);
        Assertions.assertThat(this.uses()).isEqualTo(4);
        this.run(this.console, "sakurabans templates reset * chat --confirm");
        this.saidLast(this.console, MessageKey.TEMPLATES_RESET_EVERYONE_DONE, "count", 3,
                "what", "chat", "victims", 2);

        Assertions.assertThat(this.next("chat", steve)).isZero();
        Assertions.assertThat(this.next("chat", alex)).isZero();
        Assertions.assertThat(this.next("grief", alex)).isOne();
        Assertions.assertThat(this.resets(SubjectType.TEMPLATE, "chat")).singleElement()
                .satisfies(entry -> Assertions.assertThat(entry.oldValue())
                        .isEqualTo("template uses of chat: 3 of 2 victims"));

        this.run(this.console, "sakurabans templates reset *");
        this.run(this.console, "sakurabans templates reset * --confirm");
        Assertions.assertThat(this.uses()).isZero();
        Assertions.assertThat(this.resets(SubjectType.TEMPLATE, "*")).hasSize(1);
    }

    @Test
    void onlyTheConsoleResetsForEveryone() {
        this.apply("chat", PlayerVictim.of(STEVE));
        final FakeCommandActor admin = FakeCommandActor.player(MOD, "Mod",
                Permissions.ADMIN_TEMPLATES);

        this.run(admin, "sakurabans templates reset * chat");
        this.saidLast(admin, MessageKey.RESET_CONSOLE_ONLY);
        this.run(admin, "sakurabans templates reset * chat --confirm");

        Assertions.assertThat(this.uses()).isOne();
        Assertions.assertThat(this.templates.resetAllUses("chat", MODERATOR).join())
                .isInstanceOf(AdminResult.Forbidden.class);
    }

    @Test
    void groupMateCountedByTheLadderGoesWithIt() {
        final PlayerVictim alex = PlayerVictim.of(ALEX);
        this.apply("chat", alex);
        this.service.punish(DraftPunishment.builder(
                PunishmentType.WARN, PlayerVictim.of(STEVE), CONSOLE).template("caps").build(),
                PunishOptions.defaults()).join();
        Assertions.assertThat(this.next("chat", alex)).isEqualTo(2);

        this.run(this.console, "sakurabans templates reset Alex chat");
        this.run(this.console, "sakurabans templates reset Alex chat --confirm");
        this.saidLast(this.console, MessageKey.TEMPLATES_RESET_DONE, "count", 2, "what", "chat",
                "victims", 2);
        Assertions.assertThat(this.next("chat", alex)).isZero();

        // A preset alone: only the target's own uses of it.
        this.service.punish(DraftPunishment.builder(
                PunishmentType.WARN, PlayerVictim.of(STEVE), CONSOLE).template("caps").build(),
                PunishOptions.defaults()).join();
        this.run(this.console, "sakurabans templates reset Alex caps");
        this.saidLast(this.console, MessageKey.TEMPLATES_RESET_CONFIRM, "count", 0, "what", "caps");
    }

    @Test
    void anAddressCanBeResetAndIsAuditedByItsAddress() {
        final AddressVictim address = AddressVictim.of(this.home);
        this.apply("grief", address);
        this.apply("grief", address);
        this.apply("grief", PlayerVictim.of(STEVE));
        this.apply("chat", PlayerVictim.of(ALEX));
        final String text = this.home.getHostAddress();

        this.run(this.console, "sakurabans templates reset " + text);
        // Its own uses of every template, and what the shared ladder counts for it.
        this.saidLast(this.console, MessageKey.TEMPLATES_RESET_CONFIRM, "count", 3, "victims", 2);
        this.run(this.console, "sakurabans templates reset " + text + " --confirm");
        this.saidLast(this.console, MessageKey.TEMPLATES_RESET_DONE, "count", 3, "what",
                this.rendered(MessageKey.TEMPLATES_RESET_ALL), "victims", 2, "target", text);

        Assertions.assertThat(this.next("grief", address)).isZero();
        Assertions.assertThat(this.next("grief", PlayerVictim.of(STEVE))).as("his own")
                .isOne();
        Assertions.assertThat(this.next("chat", PlayerVictim.of(ALEX))).isZero();
        Assertions.assertThat(this.resets(SubjectType.ADDRESS, text)).singleElement()
                .satisfies(entry -> Assertions.assertThat(entry.oldValue())
                        .isEqualTo("template uses of every template: 3 of 2 victims"));
    }

    @Test
    void rangesAndIdsAreNotTargets() {
        this.run(this.console, "sakurabans templates reset 203.0.113.0/24");
        this.saidLast(this.console, MessageKey.TEMPLATES_RESET_TARGET, "input", "203.0.113.0/24");
        this.run(this.console, "sakurabans templates reset #1");
        this.saidLast(this.console, MessageKey.COMMAND_ID_NOT_ALLOWED);
        this.run(this.console, "sakurabans templates reset Nobody");
        this.saidLast(this.console, MessageKey.COMMAND_UNKNOWN_TARGET, "input", "Nobody");
    }
}
