package net.serlith.sakurabans.core.enforce;

import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.model.Visibility;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.api.punish.RevocationRequest;
import net.serlith.sakurabans.api.punish.RevocationTarget;
import net.serlith.sakurabans.api.punish.RevokeResult;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.LoginAttempt;
import net.serlith.sakurabans.core.permission.Permissions;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

/** With the public line on, the victim of a lifted mute or warning is told once. */
class LiftedOnceTest extends ServiceTest {

    private FakeOnlinePlayer steve;

    @BeforeEach
    void join() {
        this.loginGate.check(new LoginAttempt(STEVE, "Steve", this.home, null)).join();
        eventually(() -> this.mutes.loaded(STEVE));
        this.steve = this.platform.join(STEVE, "Steve", this.home);
    }

    private Punishment punish(final PunishmentType type) {
        return ((PunishResult.Success) this.service.punish(DraftPunishment.builder(type,
                        PlayerVictim.of(STEVE), MODERATOR).reason("spam").build(),
                PunishOptions.builder().visibility(Visibility.QUIET).build()).join())
                .punishment();
    }

    private void revoke(final Punishment punishment, final Visibility visibility) {
        Assertions.assertThat(this.service.revoke(RevocationRequest.builder(
                        RevocationTarget.ById.of(punishment.id()), MODERATOR)
                .visibility(visibility).build()).join())
                .isInstanceOf(RevokeResult.Success.class);
    }

    private List<String> texts() {
        return this.steve.messages().stream().map(ServiceTest::plain).toList();
    }

    @Test
    void publicRevokesTellTheVictimWithThePublicLineOnly() {
        this.revoke(this.punish(PunishmentType.MUTE), Visibility.NORMAL);
        this.revoke(this.punish(PunishmentType.WARN), Visibility.NORMAL);

        Assertions.assertThat(this.texts()).containsExactly(
                this.rendered(MessageKey.BROADCAST_UNMUTE, "victim", "Steve", "revoker", "Mod",
                        "revoke_reason_suffix", ""),
                this.rendered(MessageKey.BROADCAST_UNWARN, "victim", "Steve", "revoker", "Mod",
                        "revoke_reason_suffix", ""));
    }

    @ParameterizedTest
    @EnumSource(value = Visibility.class, names = {"SILENT", "HIDDEN"})
    void revokesWithoutPublicLineTellTheVictimWithTheirOwn(final Visibility visibility) {
        this.revoke(this.punish(PunishmentType.MUTE), visibility);

        Assertions.assertThat(this.texts())
                .containsExactly(this.rendered(MessageKey.VICTIM_UNMUTED, "revoker", "Mod",
                        "revoke_reason_suffix", ""));
    }

    @Test
    void victimsWhoAreStaffGetTheStaffNoticeOnly() {
        this.steve.grant(Permissions.notify(PunishmentType.MUTE));

        this.revoke(this.punish(PunishmentType.MUTE), Visibility.NORMAL);

        Assertions.assertThat(this.texts())
                .containsExactly(this.rendered(MessageKey.NOTIFY_UNMUTE, "silent", "",
                        "revoker", "Mod", "victim", "Steve", "revoke_reason_suffix", ""));
    }
}
