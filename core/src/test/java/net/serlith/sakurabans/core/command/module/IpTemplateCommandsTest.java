package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.CompositeVictim;
import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.api.template.TemplateDuration;
import net.serlith.sakurabans.api.template.TemplateStep;
import net.serlith.sakurabans.api.template.TemplateType;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.TemplateBuilder;
import net.serlith.sakurabans.core.model.TemplateKind;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

/** A ban and an IP ban (a mute and an IP mute) are different template types. */
class IpTemplateCommandsTest extends CommandTest {

    @BeforeEach
    void templates() {
        this.known(STEVE, "Steve");
        this.templates.create(TemplateBuilder.preset("hacking", PunishmentType.BAN)
                .reason("Hacking").build(), CONSOLE).join();
        this.templates.create(TemplateBuilder.of("evasion", TemplateKind.IPBAN)
                .reason("Ban evasion").message("<red>This address is banned.</red>")
                .build(), CONSOLE).join();
        this.templates.create(TemplateBuilder.of("ads", TemplateKind.IPMUTE)
                .reason("Advertising").build(), CONSOLE).join();
        this.templates.create(TemplateBuilder.ladder("mixed").reason("Mixed")
                .steps(List.of(
                        TemplateStep.of(TemplateType.IP_MUTE,
                                TemplateDuration.fixed(Duration.ofHours(1))),
                        TemplateStep.of(TemplateType.BAN,
                                TemplateDuration.fixed(Duration.ofDays(1)))))
                .build(), CONSOLE).join();
    }

    private List<Punishment> all() {
        return this.service.query(PunishmentQuery.builder().pageSize(100).build()).join()
                .items();
    }

    @Test
    void anIpPresetIsRefusedWhereNoAddressIsPunished() {
        this.run(this.console, "ban Steve -t evasion");
        final String ipBan = this.rendered(MessageKey.TYPE_IPBAN);
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_TEMPLATE_ADDRESS, "name",
                "evasion", "type", ipBan, "command", "ipban");
        this.run(this.console, "mute Steve -t ads");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_TEMPLATE_ADDRESS, "name", "ads",
                "type", this.rendered(MessageKey.TYPE_IPMUTE), "command", "ipmute");
        // Another punishment type altogether: the type is still named as it is.
        this.run(this.console, "mute Steve -t evasion");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_TEMPLATE_TYPE, "name", "evasion",
                "type", ipBan, "command", "ipban");

        Assertions.assertThat(this.all()).isEmpty();
    }

    @Test
    void anAccountPresetIsRefusedForAnAddress() {
        for (final String line : List.of("ipban Steve -t hacking", "ban Steve --ip -t hacking",
                "ban 198.51.100.4 -t hacking", "ban 198.51.100.0/24 -t hacking")) {
            this.run(this.console, line);
            Assertions.assertThat(this.console.last()).as(line).isEqualTo(this.rendered(
                    MessageKey.PUNISH_FAILURE_TEMPLATE_ACCOUNT, "name", "hacking", "type",
                    this.rendered(MessageKey.TYPE_BAN), "command", "ban"));
        }

        Assertions.assertThat(this.all()).isEmpty();
    }

    @Test
    void anIpPresetPunishesTheAccountWithItsAddress() {
        this.run(this.console, "ipban Steve -t evasion");
        this.saidLast(this.console, MessageKey.PUNISH_BAN, "victim", "Steve");
        this.run(this.console, "tempmute Steve 1h --ip -t ads");
        this.saidLast(this.console, MessageKey.PUNISH_MUTE, "victim", "Steve");

        Assertions.assertThat(this.all()).hasSize(2).allSatisfy(punishment -> Assertions
                .assertThat(punishment.victim()).isEqualTo(CompositeVictim.of(STEVE, this.home)));
        final Punishment ban = this.all().stream()
                .filter(punishment -> punishment.type() == PunishmentType.BAN).findFirst()
                .orElseThrow();
        Assertions.assertThat(plain(this.enforcementMessages.banScreen(ban, Locale.US)))
                .isEqualTo("This address is banned.");
    }

    @Test
    void anIpPresetAlsoTakesAnAddress() {
        this.run(this.console, "ipban 198.51.100.4 -t evasion");

        this.saidLast(this.console, MessageKey.PUNISH_BAN, "victim", "198.51.100.4");
    }

    @Test
    void eachLadderStepDecidesWhetherItPunishesTheAddress() {
        this.run(this.console, "punish Steve mixed");
        this.run(this.console, "punish Steve mixed");

        Assertions.assertThat(this.all()).extracting(Punishment::victim)
                .containsExactlyInAnyOrder(CompositeVictim.of(STEVE, this.home),
                        PlayerVictim.of(STEVE));
    }

    @Test
    void anAccountStepIsRefusedWithTheIpFlagAndNotUsedUp() {
        this.run(this.console, "punish Steve mixed -I");
        this.saidLast(this.console, MessageKey.PUNISH_MUTE, "victim", "Steve");

        this.run(this.console, "punish Steve mixed -I");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_LADDER_STEP_ACCOUNT, "step", 2,
                "name", "mixed", "type", this.rendered(MessageKey.TYPE_BAN));
        Assertions.assertThat(this.all()).hasSize(1);

        this.run(this.console, "punish Steve mixed");
        this.saidLast(this.console, MessageKey.PUNISH_BAN, "victim", "Steve");
        Assertions.assertThat(this.all()).hasSize(2);
    }
}
