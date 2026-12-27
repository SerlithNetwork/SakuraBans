package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.api.template.TemplateDuration;
import net.serlith.sakurabans.api.template.TemplateStep;
import net.serlith.sakurabans.api.template.TemplateType;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.AuditAction;
import net.serlith.sakurabans.core.model.SubjectType;
import net.serlith.sakurabans.core.model.TemplateBuilder;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.storage.repository.AuditRepository;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** Template commands: {@code -t} per type, {@code /punish}, {@code /sb templates reset}. */
class LadderCommandsTest extends CommandTest {

    @BeforeEach
    void templates() {
        this.known(STEVE, "Steve");
        this.templates.create(TemplateBuilder.ladder("misconduct").reason("Misconduct")
                .steps(List.of(TemplateStep.of(TemplateType.WARN, TemplateDuration.open()),
                        TemplateStep.none(List.of("say {victim} is on probation")),
                        TemplateStep.of(TemplateType.MUTE,
                                TemplateDuration.fixed(Duration.ofDays(1)))))
                .build(), CONSOLE).join();
        this.templates.create(TemplateBuilder.ladder("secret").reason("Secret")
                .permissionRequired(true)
                .steps(List.of(TemplateStep.of(TemplateType.BAN, TemplateDuration.permanent())))
                .build(), CONSOLE).join();
        this.templates.create(TemplateBuilder.preset("spam", PunishmentType.MUTE)
                .reason("Spam").build(), CONSOLE).join();
        this.templates.create(TemplateBuilder.preset("hacking", PunishmentType.BAN)
                .reason("Hacking").duration(TemplateDuration.fixed(Duration.ofDays(30)))
                .build(), CONSOLE).join();
    }

    private List<Punishment> all() {
        return this.service.query(PunishmentQuery.builder().pageSize(100).build()).join()
                .items();
    }

    @Test
    void punishAppliesTheNextStepAndSaysWhatHappened() {
        this.run(this.console, "punish Steve misconduct");
        this.saidLast(this.console, MessageKey.PUNISH_WARN, "victim", "Steve", "reason",
                "Misconduct");

        this.run(this.console, "punish Steve misconduct -r swearing");
        this.saidLast(this.console, MessageKey.PUNISH_ACTIONS_ONLY, "step", 2, "name",
                "misconduct", "victim", "Steve");
        Assertions.assertThat(this.platform.consoleCommands())
                .containsExactly("say Steve is on probation");

        this.run(this.console, "punish Steve misconduct -s --server lobby -r spamming");
        this.saidLast(this.console, MessageKey.PUNISH_MUTE, "victim", "Steve", "reason",
                "spamming");
        Assertions.assertThat(this.all()).extracting(Punishment::type)
                .containsExactlyInAnyOrder(PunishmentType.WARN, PunishmentType.MUTE);
        Assertions.assertThat(this.all()).filteredOn(p -> p.type() == PunishmentType.MUTE)
                .singleElement().satisfies(mute -> {
                    Assertions.assertThat(mute.scope()).isEqualTo(ServerScope.of("lobby"));
                    Assertions.assertThat(this.announced(mute)).isEqualTo(Visibility.SILENT);
                    Assertions.assertThat(mute.template().orElseThrow().step()).hasValue(2);
                });
    }

    @Test
    void punishTakesLaddersOnlyWithItsOwnPermissions() {
        this.run(this.console, "punish Steve nothing");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_NO_LADDER, "name", "nothing");
        this.run(this.console, "punish Steve spam");
        final String mute = this.rendered(MessageKey.TYPE_MUTE);
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_NOT_A_LADDER, "name", "spam",
                "type", mute, "command", "mute");

        // Only sakurabans.punish: no ban, warn or mute permission is needed.
        final FakeCommandActor helper = FakeCommandActor.player(MOD, "Helper",
                Permissions.PUNISH);
        this.platform.join(MOD, "Helper", this.home).grant(Permissions.PUNISH);
        this.run(helper, "punish Steve misconduct");
        this.saidLast(helper, MessageKey.PUNISH_WARN, "victim", "Steve");
        this.run(helper, "punish Steve secret");
        this.saidLast(helper, MessageKey.PUNISH_FAILURE_TEMPLATE_NO_PERMISSION, "name", "secret");
        this.run(helper, "punish Steve misconduct -s");
        Assertions.assertThat(helper.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_FLAG_NO_PERMISSION));
        this.run(helper, "punish Steve misconduct -I");
        Assertions.assertThat(helper.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_FLAG_NO_PERMISSION));

        final FakeCommandActor banner = FakeCommandActor.player(UUID.randomUUID(), "Banner",
                Permissions.punish(PunishmentType.BAN));
        this.run(banner, "punish Steve misconduct");
        this.saidLast(banner, MessageKey.ERROR_NO_PERMISSION);
        Assertions.assertThat(this.all()).hasSize(1);
    }

    @Test
    void punishWithTheIpFlagNamesThePlayerAndAddress() {
        this.platform.join(STEVE, "Steve", this.home);
        this.run(this.console, "punish Steve misconduct -I");

        Assertions.assertThat(this.all()).singleElement().satisfies(warning -> Assertions
                .assertThat(warning.victim()).isEqualTo(CompositeVictim.of(STEVE, this.home)));
    }

    @Test
    void templateFlagsTakePresetsOfTheirCommandsType() {
        this.run(this.console, "ban Steve -t misconduct");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_TEMPLATE_LADDER, "name",
                "misconduct", "command", "punish");
        this.run(this.console, "ban Steve -t spam");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_TEMPLATE_TYPE, "name", "spam",
                "type", this.rendered(MessageKey.TYPE_MUTE), "command", "mute");
        this.run(this.console, "ban Steve -t hacking -d 1h");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_TEMPLATE_DURATION, "name",
                "hacking", "command", "ban");
        this.run(this.console, "tempban Steve 1h -t hacking");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_TEMPLATE_DURATION, "name", "hacking");
        Assertions.assertThat(this.all()).isEmpty();

        this.run(this.console, "tempmute Steve 2h -t spam");
        this.saidLast(this.console, MessageKey.PUNISH_MUTE, "victim", "Steve");
        this.run(this.console, "ban Steve -t hacking");
        Assertions.assertThat(this.all()).extracting(Punishment::type)
                .containsExactlyInAnyOrder(PunishmentType.MUTE, PunishmentType.BAN);
    }

    @Test
    void resetsForgetUsesOnlyAfterConfirmation() {
        this.run(this.console, "punish Steve misconduct");
        this.run(this.console, "punish Steve misconduct");
        this.run(this.console, "punish Steve secret");
        Assertions.assertThat(this.templates.nextStep("misconduct",
                PlayerVictim.of(STEVE)).join()).hasValue(2);

        this.run(this.console, "sakurabans templates reset Steve misconduct");
        this.saidLast(this.console, MessageKey.TEMPLATES_RESET_CONFIRM, "count", 2, "what",
                "misconduct", "victims", 1);
        Assertions.assertThat(this.templates.nextStep("misconduct",
                PlayerVictim.of(STEVE)).join()).hasValue(2);
        this.run(this.console, "sakurabans templates reset Steve misconduct --confirm");
        this.saidLast(this.console, MessageKey.TEMPLATES_RESET_DONE, "count", 2, "what",
                "misconduct", "victims", 1, "target", "Steve");
        Assertions.assertThat(this.templates.nextStep("misconduct",
                PlayerVictim.of(STEVE)).join()).hasValue(0);
        // Punishments stay; only the progress goes.
        Assertions.assertThat(this.all()).hasSize(2);

        this.run(this.console, "sakurabans templates reset Steve");
        this.run(this.console, "sakurabans templates reset Steve --confirm");
        this.saidLast(this.console, MessageKey.TEMPLATES_RESET_DONE, "count", 1, "victims", 1,
                "target", "Steve");
        Assertions.assertThat(new AuditRepository(this.storage).about(SubjectType.PLAYER,
                        STEVE.toString(), 10).join())
                .extracting(entry -> entry.action())
                .as("newest first; the action-only step is audited too")
                .containsExactly(AuditAction.RESET, AuditAction.RESET, AuditAction.APPLY);

        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod", Permissions.PUNISH);
        this.run(mod, "sakurabans templates reset Steve --confirm");
        this.saidLast(mod, MessageKey.ERROR_NO_PERMISSION);
    }

    @Test
    void punishRefusesAnUnknownScopeAndBothOverrideFlags() {
        this.run(this.console, "punish Steve misconduct --server nowhere");
        this.saidLast(this.console, MessageKey.COMMAND_SCOPE_UNKNOWN_SERVER, "input", "nowhere");
        this.run(this.console, "punish Steve misconduct --scope category:nothing");
        this.saidLast(this.console, MessageKey.COMMAND_SCOPE_UNKNOWN_CATEGORY, "input", "nothing");
        this.run(this.console, "punish Steve misconduct --server \"a:b\"");
        this.saidLast(this.console, MessageKey.COMMAND_SCOPE_INVALID_NAME);
        this.run(this.console, "punish Steve misconduct -o -N");
        this.saidLast(this.console, MessageKey.COMMAND_OVERRIDE_CONFLICT);
        this.run(this.console, "punish 203.0.113.9/32 misconduct");
        this.saidLast(this.console, MessageKey.COMMAND_RANGE_SINGLE_ADDRESS);
        Assertions.assertThat(this.all()).isEmpty();
    }
}
