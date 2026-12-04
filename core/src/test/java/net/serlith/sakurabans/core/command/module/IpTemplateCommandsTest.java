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
        Assertions.assertThat(this.console.last()).contains(
                "evasion is a template of type IP ban", "punishes an address", "/ipban");
        this.run(this.console, "mute Steve -t ads");
        Assertions.assertThat(this.console.last()).contains(
                "ads is a template of type IP mute", "/ipmute");
        // Another punishment type altogether: the type is still named as it is.
        this.run(this.console, "mute Steve -t evasion");
        Assertions.assertThat(this.console.last()).contains(
                "evasion is a template of type IP ban", "use it with /ipban");

        Assertions.assertThat(this.all()).isEmpty();
    }

    @Test
    void anAccountPresetIsRefusedForAnAddress() {
        for (final String line : List.of("ipban Steve -t hacking", "ban Steve --ip -t hacking",
                "ban 198.51.100.4 -t hacking", "ban 198.51.100.0/24 -t hacking")) {
            this.run(this.console, line);
            Assertions.assertThat(this.console.last()).as(line).contains(
                    "hacking is a template of type ban", "an account, not an address", "/ban");
        }

        Assertions.assertThat(this.all()).isEmpty();
    }

    @Test
    void anIpPresetPunishesTheAccountWithItsAddress() {
        this.run(this.console, "ipban Steve -t evasion");
        Assertions.assertThat(this.console.last()).contains("Banned Steve");
        this.run(this.console, "tempmute Steve 1h --ip -t ads");
        Assertions.assertThat(this.console.last()).contains("Muted Steve");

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

        Assertions.assertThat(this.console.last()).contains("Banned 198.51.100.4");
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
        Assertions.assertThat(this.console.last()).contains("Muted Steve");

        this.run(this.console, "punish Steve mixed -I");
        Assertions.assertThat(this.console.last()).contains(
                "Step 2 of mixed is of type ban", "an account, not an address", "without --ip");
        Assertions.assertThat(this.all()).hasSize(1);

        this.run(this.console, "punish Steve mixed");
        Assertions.assertThat(this.console.last()).contains("Banned Steve");
        Assertions.assertThat(this.all()).hasSize(2);
    }
}
