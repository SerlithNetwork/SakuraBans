package net.serlith.sakurabans.core.enforce;

import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.fake.FakePlatform;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.LoginAttempt;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

/**
 * A proxy that doesn't check server connections has the same gap between its login check
 * and the moment it lists the player; their first server is where it looks again.
 */
class ProxyJoinBanCheckTest extends ServiceTest {

    ProxyJoinBanCheckTest() {
        super(new FakePlatform(Set.of("lobby", "survival"), List.of("lobby")));
    }

    @Override
    protected boolean proxy() {
        return true;
    }

    @Override
    protected String configYaml() {
        return "notifications:\n  public: []\nenforcement:\n  enforce-server-switch: false\n";
    }

    @Test
    void banIssuedBetweenTheLoginCheckAndTheFirstServerDisconnectsThePlayer() {
        final LoginAttempt attempt = new LoginAttempt(STEVE, "Steve", this.home, null);
        Assertions.assertThat(this.loginGate.check(attempt).join())
                .isInstanceOf(LoginDecision.Allowed.class);
        this.service.punish(DraftPunishment.builder(PunishmentType.BAN, PlayerVictim.of(STEVE),
                MODERATOR).reason("griefing").build(), PunishOptions.defaults()).join();
        Assertions.assertThat(this.loginGate.checkServer(attempt, "survival", true).join())
                .as("server connections aren't checked").isInstanceOf(LoginDecision.Allowed.class);
        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", this.home, null,
                "survival");

        this.loginGate.joined(STEVE);

        // Banned everywhere: no fallback takes them.
        eventually(() -> steve.disconnectReason().isPresent());
        Assertions.assertThat(plain(steve.disconnectReason().orElseThrow()))
                .matches(this.saying(MessageKey.SCREEN_BAN, "reason", "griefing"));
    }
}
