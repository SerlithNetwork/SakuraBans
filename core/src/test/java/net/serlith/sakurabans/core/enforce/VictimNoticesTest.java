package net.serlith.sakurabans.core.enforce;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.*;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.LoginAttempt;
import net.serlith.sakurabans.core.sync.SyncPacket;
import org.assertj.core.api.Assertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.util.List;

/** What the punished player is told: visibility on mutes and warnings, and their lifting. */
class VictimNoticesTest extends ServiceTest {

    private FakeOnlinePlayer steve;

    // What the victim gets besides the public line; NotificationServiceTest has that one.
    @Override
    protected String configYaml() {
        return "notifications:\n  public: []\n";
    }

    @BeforeEach
    void join() {
        this.loginGate.check(new LoginAttempt(STEVE, "Steve", this.home, null)).join();
        eventually(() -> this.mutes.loaded(STEVE));
        this.steve = this.platform.join(STEVE, "Steve", this.home);
    }

    private Punishment punish(final PunishmentType type, final Visibility visibility) {
        return this.punish(type, visibility, null, OverridePolicy.REJECT);
    }

    private Punishment punish(final PunishmentType type, final Visibility visibility,
            final @Nullable Duration duration, final OverridePolicy policy) {
        return ((PunishResult.Success) this.service.punish(DraftPunishment.builder(type,
                        PlayerVictim.of(STEVE), MODERATOR).reason("spam").duration(duration)
                .build(), PunishOptions.builder().visibility(visibility).override(policy)
                .build()).join()).punishment();
    }

    private void revoke(final Punishment punishment, final Visibility visibility,
            final @Nullable String reason) {
        Assertions.assertThat(this.service.revoke(RevocationRequest.builder(
                        RevocationTarget.ById.of(punishment.id()), MODERATOR)
                .visibility(visibility).reason(reason).build()).join())
                .isInstanceOf(RevokeResult.Success.class);
    }

    private List<String> texts() {
        return this.steve.messages().stream().map(ServiceTest::plain).toList();
    }

    @Test
    void quietMutesAreEnforcedWithoutTellingTheVictim() {
        this.punish(PunishmentType.MUTE, Visibility.QUIET);

        Assertions.assertThat(this.steve.messages()).isEmpty();
        Assertions.assertThat(this.steve.notices()).isEmpty();
        Assertions.assertThat(this.service.cachedMute(STEVE)).isPresent();
        Assertions.assertThat(this.chatGate.checkChat(this.steve, "hello"))
                .isInstanceOfSatisfying(ChatDecision.Denied.class, denied ->
                        Assertions.assertThat(plain(denied.message()))
                                .matches(this.saying(MessageKey.CHAT_MUTED)));
    }

    @Test
    void quietWarningsAreNeverShownNotEvenAtTheNextJoin() {
        this.punish(PunishmentType.WARN, Visibility.QUIET);
        Assertions.assertThat(this.steve.messages()).isEmpty();

        // Warned quietly while away: not shown when they come back either.
        this.platform.leave(STEVE);
        this.punish(PunishmentType.WARN, Visibility.QUIET);
        this.steve = this.platform.join(STEVE, "Steve", this.home);
        this.loginGate.joined(STEVE);
        Assertions.assertThat(this.punishments.unacknowledgedWarnings(STEVE,
                this.clock.instant()).join()).isEmpty();
        Assertions.assertThat(this.steve.messages()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = Visibility.class, names = {"NORMAL", "SILENT", "HIDDEN"})
    void otherLevelsStillTellTheVictim(final Visibility visibility) {
        this.punish(PunishmentType.MUTE, visibility);
        this.punish(PunishmentType.WARN, visibility);

        Assertions.assertThat(this.texts()).hasSize(2).satisfiesExactly(
                mute -> Assertions.assertThat(mute)
                        .matches(this.saying(MessageKey.VICTIM_MUTED, "reason", "spam")),
                warn -> Assertions.assertThat(warn)
                        .matches(this.saying(MessageKey.VICTIM_WARNED, "reason", "spam")));
    }

    @ParameterizedTest
    @EnumSource(value = Visibility.class, names = {"NORMAL", "SILENT", "HIDDEN"})
    void theVictimIsToldWhenTheirMuteOrWarningIsLifted(final Visibility visibility) {
        final Punishment mute = this.punish(PunishmentType.MUTE, Visibility.QUIET);
        final Punishment warn = this.punish(PunishmentType.WARN, Visibility.QUIET);

        this.revoke(mute, visibility, "appealed");
        this.revoke(warn, visibility, null);

        Assertions.assertThat(this.texts()).containsExactly(
                this.rendered(MessageKey.VICTIM_UNMUTED, "revoker", "Mod",
                        "revoke_reason_suffix", this.rendered(
                                MessageKey.VICTIM_REVOKE_REASON_SUFFIX, "revoke_reason",
                                "appealed")),
                this.rendered(MessageKey.VICTIM_UNWARNED, "revoker", "Mod",
                        "revoke_reason_suffix", ""));
        Assertions.assertThat(this.service.cachedMute(STEVE)).isEmpty();
    }

    @Test
    void quietRevocationsExpiriesAndReplacementsTellTheVictimNothing() {
        this.revoke(this.punish(PunishmentType.MUTE, Visibility.QUIET), Visibility.QUIET, "x");
        this.revoke(this.punish(PunishmentType.WARN, Visibility.QUIET), Visibility.QUIET, "x");

        this.punish(PunishmentType.MUTE, Visibility.QUIET, Duration.ofMinutes(1),
                OverridePolicy.REJECT);
        this.punish(PunishmentType.MUTE, Visibility.QUIET, Duration.ofMinutes(5),
                OverridePolicy.REPLACE);
        this.now.set(this.now.get().plus(Duration.ofMinutes(10)));
        this.sweeper.sweep().join();

        Assertions.assertThat(this.steve.messages()).isEmpty();
    }

    @Test
    void anotherInstanceTellsTheVictimAsThePacketSays() {
        final SyncReceiver receiver = this.syncReceiver();
        final Punishment quiet = this.unenforced(PunishmentType.WARN);
        final Punishment hidden = this.unenforced(PunishmentType.WARN);
        final Punishment mute = this.unenforced(PunishmentType.MUTE);

        // Nothing about the command is stored: the packet says how it is announced.
        receiver.handle(new SyncPacket.PunishmentEnforcePacket(quiet.id(), null,
                Visibility.QUIET)).join();
        Assertions.assertThat(this.steve.messages()).isEmpty();
        receiver.handle(new SyncPacket.PunishmentEnforcePacket(hidden.id(), null,
                Visibility.HIDDEN)).join();
        receiver.handle(new SyncPacket.PunishmentEnforcePacket(mute.id(), null,
                Visibility.SILENT)).join();

        Assertions.assertThat(this.texts()).satisfiesExactly(
                warn -> Assertions.assertThat(warn)
                        .matches(this.saying(MessageKey.VICTIM_WARNED, "reason", "spam")),
                told -> Assertions.assertThat(told)
                        .matches(this.saying(MessageKey.VICTIM_MUTED, "reason", "spam")));
    }

    private Punishment unenforced(final PunishmentType type) {
        return ((PunishResult.Success) this.service.punish(DraftPunishment.builder(type,
                        PlayerVictim.of(STEVE), MODERATOR).reason("spam").build(),
                PunishOptions.builder().enforce(false).build()).join()).punishment();
    }

    @Test
    void shadowMutesEndUnnoticed() {
        final Punishment shadow = ((PunishResult.Success) this.service.punish(
                DraftPunishment.builder(PunishmentType.MUTE, PlayerVictim.of(STEVE), MODERATOR)
                        .shadow(true).build(), PunishOptions.defaults()).join()).punishment();

        this.revoke(shadow, Visibility.NORMAL, null);

        Assertions.assertThat(this.steve.messages()).isEmpty();
    }

    @Test
    void anotherInstanceTellsTheVictimOfRevocationsItHears() {
        final Punishment mute = ((PunishResult.Success) this.service.punish(
                DraftPunishment.builder(PunishmentType.MUTE, PlayerVictim.of(STEVE), MODERATOR)
                        .build(), PunishOptions.builder().visibility(Visibility.QUIET)
                        .enforce(false).build()).join()).punishment();
        final SyncReceiver receiver = this.syncReceiver();
        receiver.handle(new SyncPacket.PunishmentEnforcePacket(mute.id(), null,
                Visibility.QUIET)).join();
        Assertions.assertThat(this.service.cachedMute(STEVE)).isPresent();
        Assertions.assertThat(this.steve.messages()).as("a quiet mute, here too").isEmpty();

        this.punishments.end(mute.id(), EndKind.REVOKED, this.now.get(), MODERATOR, "ok").join();
        receiver.handle(new SyncPacket.PunishmentRevokePacket(mute.id(), Visibility.SILENT))
                .join();

        Assertions.assertThat(this.texts()).containsExactly(
                this.rendered(MessageKey.VICTIM_UNMUTED, "revoker", "Mod",
                        "revoke_reason_suffix", this.rendered(
                                MessageKey.VICTIM_REVOKE_REASON_SUFFIX, "revoke_reason", "ok")));
        Assertions.assertThat(this.service.cachedMute(STEVE)).isEmpty();
    }
}
