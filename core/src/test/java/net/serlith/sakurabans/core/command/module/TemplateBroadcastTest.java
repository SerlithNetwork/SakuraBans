package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.template.LadderTemplate;
import net.serlith.sakurabans.api.template.TemplateDuration;
import net.serlith.sakurabans.api.template.TemplateInfo;
import net.serlith.sakurabans.api.template.TemplateStep;
import net.serlith.sakurabans.api.template.TemplateType;
import net.serlith.sakurabans.api.validation.ValidationException;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.configuration.TemplateFiles;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.AdminResult;
import net.serlith.sakurabans.core.model.StoredTemplate;
import net.serlith.sakurabans.core.model.TemplateBuilder;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** A template's and a step's own public line, in place of the network's. */
class TemplateBroadcastTest extends CommandTest {

    private FakeOnlinePlayer staff;
    private FakeOnlinePlayer bystander;

    @Override
    protected String configYaml() {
        return "notifications:\n  public: [ban, mute, warn]\n";
    }

    @BeforeEach
    void fixture() {
        final var elsewhere = InetAddresses.parseLiteral("198.51.100.1").orElseThrow();
        this.staff = this.platform.join(UUID.randomUUID(), "Staff", elsewhere).grant(
                Permissions.notify(PunishmentType.BAN), Permissions.notify(PunishmentType.WARN),
                Permissions.notify(PunishmentType.MUTE));
        this.bystander = this.platform.join(UUID.randomUUID(), "Bystander", elsewhere);
        this.known(STEVE, "Steve");
    }

    private void create(final TemplateInfo template) {
        Assertions.assertThat(this.templates.create(template, CONSOLE).join())
                .isInstanceOf(AdminResult.Ok.class);
    }

    private static TemplateInfo ladder() {
        return TemplateBuilder.ladder("toxicity")
                .reason("Toxic")
                .broadcast("ladder <victim>")
                .steps(List.of(
                        TemplateStep.builder(TemplateType.WARN, TemplateDuration.open())
                                .broadcast("step <victim>").build(),
                        TemplateStep.of(TemplateType.MUTE,
                                TemplateDuration.fixed(Duration.ofHours(1)))))
                .build();
    }

    private String playersRead() {
        return ServiceTest.plain(this.bystander.messages().getLast());
    }

    @Test
    void theTemplatesTextReplacesThePublicLine() {
        this.create(TemplateBuilder.preset("hacking", PunishmentType.BAN).reason("Hacking")
                .broadcast("<victim> caught: <reason>").build());

        this.run(this.console, "ban Steve --template hacking");

        Assertions.assertThat(this.playersRead()).isEqualTo("Steve caught: Hacking");
        Assertions.assertThat(this.staff.messages()).singleElement()
                .extracting(ServiceTest::plain).matches(this.saying(MessageKey.NOTIFY_BAN));
    }

    @Test
    void theStepsTextWinsOverTheTemplates() {
        this.create(ladder());

        this.run(this.console, "punish Steve toxicity");
        Assertions.assertThat(this.playersRead()).isEqualTo("step Steve");

        this.run(this.console, "punish Steve toxicity");
        Assertions.assertThat(this.playersRead()).isEqualTo("ladder Steve");
    }

    @Test
    void blankTextsTellPlayersNothing() {
        this.create(TemplateBuilder.preset("hacking", PunishmentType.BAN).reason("Hacking")
                .broadcast("").build());

        this.run(this.console, "ban Steve --template hacking");

        Assertions.assertThat(this.bystander.messages()).isEmpty();
        Assertions.assertThat(this.staff.messages()).hasSize(1);
    }

    @Test
    void punishmentsWithoutSuchTextsReadTheNetworksLine() {
        this.create(TemplateBuilder.preset("hacking", PunishmentType.BAN).reason("Hacking")
                .build());

        this.run(this.console, "ban Steve --template hacking");

        Assertions.assertThat(this.playersRead()).matches(this.saying(MessageKey.BROADCAST_BAN));
    }

    @Test
    void theTextIsStoredAndWrittenToFiles() {
        this.create(ladder());

        final TemplateInfo stored = this.templateRepository.all().join().stream()
                .map(StoredTemplate::template).findFirst().orElseThrow();
        Assertions.assertThat(stored.broadcast()).contains("ladder <victim>");
        Assertions.assertThat(((LadderTemplate) stored).steps().getFirst().broadcast())
                .contains("step <victim>");

        final TemplateFiles.Read read = TemplateFiles.definition("toxicity",
                TemplateFiles.tree(stored), "templates.toxicity", null);
        Assertions.assertThat(read.errors()).isEmpty();
        Assertions.assertThat(read.templates()).singleElement().isEqualTo(stored);
    }

    @Test
    void stepsWithoutPunishmentTakeNoText() {
        Assertions.assertThatThrownBy(() -> TemplateStep.builder(null, TemplateDuration.open())
                        .actions(List.of("say hi")).broadcast("text").build())
                .isInstanceOf(ValidationException.class);
    }
}
