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
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.LoginAttempt;
import org.assertj.core.api.Assertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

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

    /** The screen of a temporary ban of an account with that much time left. */
    private Predicate<String> left(final Duration remaining) {
        return this.saying(MessageKey.SCREEN_BAN_TEMPORARY, "remaining",
                this.lasting(remaining));
    }

    @Test
    void theTimeLeftIsRoundedUpToTheSecond() {
        final Punishment ban = this.ban(PlayerVictim.of(STEVE), Duration.ofHours(1));

        this.now.set(this.now.get().plusMillis(40));
        Assertions.assertThat(this.screen(ban)).matches(this.left(Duration.ofHours(1)));

        final Duration under = Duration.ofMinutes(59).plusSeconds(59);
        this.now.set(this.now.get().plusMillis(960));
        Assertions.assertThat(this.screen(ban)).matches(this.left(under));
        this.now.set(this.now.get().plusMillis(1));
        Assertions.assertThat(this.screen(ban)).matches(this.left(under));
    }

    @Test
    void theTimeLeftOfLongBansIsRoundedUpToTheSmallerUnitShown() {
        final Punishment ban = this.ban(PlayerVictim.of(STEVE), Duration.ofDays(365));

        this.now.set(this.now.get().plusSeconds(3));
        Assertions.assertThat(this.screen(ban)).matches(this.left(Duration.ofDays(365)));

        this.now.set(this.now.get().plus(Duration.ofHours(1)));
        Assertions.assertThat(this.screen(ban))
                .matches(this.left(Duration.ofDays(364).plusHours(23)));
    }

    @Test
    void anAccountBanNamesTheAccount() {
        this.names.put(STEVE, "Steve");

        Assertions.assertThat(this.screen(this.ban(PlayerVictim.of(STEVE), null)))
                .matches(this.saying(MessageKey.SCREEN_BAN, "victim", "Steve", "reason",
                        "cheating", "remaining", this.rendered(MessageKey.TIME_PERMANENT)));
        Assertions.assertThat(this.screen(this.ban(PlayerVictim.of(ALEX), Duration.ofDays(1))))
                .matches(this.saying(MessageKey.SCREEN_BAN_TEMPORARY));
    }

    @Test
    void anAddressBanNamesNeitherTheAccountNorTheAddress() {
        this.names.put(STEVE, "Steve");
        final List<Punishment> bans = List.of(
                this.ban(CompositeVictim.of(STEVE, this.home), null),
                this.ban(CompositeVictim.of(ALEX, this.home), Duration.ofDays(1)),
                this.ban(AddressVictim.of(this.home), Duration.ofDays(2)),
                this.ban(AddressRangeVictim.of(this.home, 24), null));

        // The address screens have no line for the account.
        Assertions.assertThat(bans).allSatisfy(ban -> Assertions.assertThat(this.screen(ban))
                .matches(this.saying(ban.permanent() ? MessageKey.SCREEN_IPBAN
                        : MessageKey.SCREEN_IPBAN_TEMPORARY, "operator", "Mod", "reason",
                        "cheating"))
                .doesNotContain("Steve", "203.0."));
    }

    @Test
    void anAltRefusedByAnIpBanIsNotShownWhoseBanItIs() {
        this.names.put(STEVE, "Steve");
        this.ban(CompositeVictim.of(STEVE, this.home), null);

        Assertions.assertThat(this.loginGate.check(new LoginAttempt(ALEX, "Alex", this.home,
                null)).join()).isInstanceOfSatisfying(LoginDecision.Denied.class, denied ->
                Assertions.assertThat(plain(denied.screen()))
                        .matches(this.saying(MessageKey.SCREEN_IPBAN, "reason", "cheating"))
                        .doesNotContain("Steve", "203.0."));
    }
}
