package net.serlith.sakurabans.core.enforce;

import net.serlith.sakurabans.api.event.PlayerDenyEvent;
import net.serlith.sakurabans.api.model.AddressVictim;
import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.model.Victim;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.LoginAttempt;
import net.serlith.sakurabans.core.permission.Permissions;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * A ban issued after a player's login check passed and before the server lists them reaches
 * nobody when it is enforced; the join looks again.
 */
class JoinBanCheckTest extends ServiceTest {

    @Override
    protected String configYaml() {
        return "notifications:\n  public: []\n";
    }

    private LoginAttempt steve() {
        return new LoginAttempt(STEVE, "Steve", this.home, null);
    }

    private void ban() {
        this.ban(PlayerVictim.of(STEVE), "griefing");
    }

    private void ban(final Victim victim, final String reason) {
        this.service.punish(DraftPunishment.builder(PunishmentType.BAN, victim, MODERATOR)
                .reason(reason).build(), PunishOptions.defaults()).join();
    }

    private void letSteveIn() {
        this.bus.subscribe(PlayerDenyEvent.class, event -> event.cancelled(true));
    }

    @Test
    void banLetThroughByDenyHandlerAtTheLoginCheckIsLeftAloneAtTheJoin() {
        this.ban();
        this.letSteveIn();
        Assertions.assertThat(this.loginGate.check(this.steve()).join())
                .isInstanceOf(LoginDecision.Allowed.class);
        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", this.home);

        this.loginGate.joined(STEVE);
        // Answered after the first lookup: an address ban issued now is enforced at once.
        this.ban(AddressVictim.of(this.home), "later");

        eventually(() -> steve.disconnectReason().isPresent());
        Assertions.assertThat(plain(steve.disconnectReason().orElseThrow()))
                .as("not the ban the handler let through")
                .matches(this.saying(MessageKey.SCREEN_IPBAN, "reason", "later"));
    }

    @Test
    void newBanAfterLoginCheckWithDenyHandlerIsEnforcedAtTheJoin() {
        this.ban();
        this.letSteveIn();
        Assertions.assertThat(this.loginGate.check(this.steve()).join())
                .isInstanceOf(LoginDecision.Allowed.class);
        // Not listed yet: enforcing it finds nobody.
        this.ban(AddressVictim.of(this.home), "new ban");
        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", this.home);
        Assertions.assertThat(steve.disconnectReason()).isEmpty();

        this.loginGate.joined(STEVE);

        eventually(() -> steve.disconnectReason().isPresent());
        Assertions.assertThat(plain(steve.disconnectReason().orElseThrow()))
                .matches(this.saying(MessageKey.SCREEN_IPBAN, "reason", "new ban"));
    }

    @Test
    void banIssuedBetweenTheLoginCheckAndTheJoinDisconnectsThePlayer() {
        Assertions.assertThat(this.loginGate.check(this.steve()).join())
                .isInstanceOf(LoginDecision.Allowed.class);
        // Not listed yet: enforcing the ban finds nobody.
        this.ban();
        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", this.home);
        Assertions.assertThat(steve.disconnectReason()).isEmpty();

        this.loginGate.joined(STEVE);

        eventually(() -> steve.disconnectReason().isPresent());
        Assertions.assertThat(plain(steve.disconnectReason().orElseThrow()))
                .matches(this.saying(MessageKey.SCREEN_BAN, "victim", "Steve", "reason",
                        "griefing"));
        Assertions.assertThat(steve.networkKicked()).as("network-kick is off").isFalse();
    }

    @Test
    void staffHearOfNoAttemptForThatKickNorForTheFallbackRefusal() {
        final FakeOnlinePlayer staff = this.platform.join(ALEX, "Alex", this.home)
                .grant(Permissions.NOTIFY_ATTEMPT_JOIN);
        this.loginGate.check(this.steve()).join();
        this.ban();
        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", this.home);

        this.loginGate.joined(STEVE);
        eventually(() -> steve.disconnectReason().isPresent());
        // What a proxy's fallback server would see next.
        this.platform.leave(STEVE);
        Assertions.assertThat(this.loginGate.check(this.steve()).join())
                .isInstanceOf(LoginDecision.Denied.class);

        Assertions.assertThat(staff.messages())
                .noneMatch(this.showing(MessageKey.NOTIFY_ATTEMPT_JOIN));
    }
}
