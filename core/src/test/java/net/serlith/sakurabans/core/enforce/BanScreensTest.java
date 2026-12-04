package net.serlith.sakurabans.core.enforce;

import net.serlith.sakurabans.api.model.AddressRangeVictim;
import net.serlith.sakurabans.api.model.AddressVictim;
import net.serlith.sakurabans.api.model.CompositeVictim;
import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.model.Victim;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.model.LoginAttempt;
import org.assertj.core.api.Assertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

/** The ban screens: which one a victim's kind gets, and the time left on them. */
class BanScreensTest extends ServiceTest {

    private Punishment ban(final Victim victim, final @Nullable Duration duration) {
        return ((PunishResult.Success) this.service.punish(DraftPunishment.builder(
                        PunishmentType.BAN, victim, MODERATOR).reason("cheating")
                .duration(duration).build(), PunishOptions.defaults()).join()).punishment();
    }

    private String screen(final Punishment ban) {
        return plain(this.enforcementMessages.banScreen(ban, Locale.US));
    }

    @Test
    void theTimeLeftIsRoundedUpToTheSecond() {
        final Punishment ban = this.ban(PlayerVictim.of(STEVE), Duration.ofHours(1));

        this.now.set(this.now.get().plusMillis(40));
        Assertions.assertThat(this.screen(ban)).contains("Expiration: 1 hour\n");

        this.now.set(this.now.get().plusMillis(960));
        Assertions.assertThat(this.screen(ban))
                .contains("Expiration: 59 minutes and 59 seconds\n");
        this.now.set(this.now.get().plusMillis(1));
        Assertions.assertThat(this.screen(ban))
                .contains("Expiration: 59 minutes and 59 seconds\n");
    }

    @Test
    void theTimeLeftOfLongBansIsRoundedUpToTheSmallerUnitShown() {
        final Punishment ban = this.ban(PlayerVictim.of(STEVE), Duration.ofDays(365));

        this.now.set(this.now.get().plusSeconds(3));
        Assertions.assertThat(this.screen(ban)).contains("Expiration: 1 year\n");

        this.now.set(this.now.get().plus(Duration.ofHours(1)));
        Assertions.assertThat(this.screen(ban)).contains("Expiration: 364 days and 23 hours\n");
    }

    @Test
    void anAccountBanNamesTheAccount() {
        this.names.put(STEVE, "Steve");

        Assertions.assertThat(this.screen(this.ban(PlayerVictim.of(STEVE), null)))
                .contains("Username: Steve", "cheating", "permanent");
        Assertions.assertThat(this.screen(this.ban(PlayerVictim.of(ALEX), Duration.ofDays(1))))
                .contains("Username: ");
    }

    @Test
    void anAddressBanNamesNeitherTheAccountNorTheAddress() {
        this.names.put(STEVE, "Steve");
        final List<Punishment> bans = List.of(
                this.ban(CompositeVictim.of(STEVE, this.home), null),
                this.ban(CompositeVictim.of(ALEX, this.home), Duration.ofDays(1)),
                this.ban(AddressVictim.of(this.home), Duration.ofDays(2)),
                this.ban(AddressRangeVictim.of(this.home, 24), null));

        Assertions.assertThat(bans).allSatisfy(ban -> Assertions.assertThat(this.screen(ban))
                .contains("Staff: Mod", "Reason: cheating", "Expiration: ")
                .doesNotContain("Username", "Steve", "203.0."));
    }

    @Test
    void anAltRefusedByAnIpBanIsNotShownWhoseBanItIs() {
        this.names.put(STEVE, "Steve");
        this.ban(CompositeVictim.of(STEVE, this.home), null);

        Assertions.assertThat(this.loginGate.check(new LoginAttempt(ALEX, "Alex", this.home,
                null)).join()).isInstanceOfSatisfying(LoginDecision.Denied.class, denied ->
                Assertions.assertThat(plain(denied.screen()))
                        .contains("Reason: cheating")
                        .doesNotContain("Username", "Steve", "203.0."));
    }
}
