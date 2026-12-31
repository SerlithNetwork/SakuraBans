package net.serlith.sakurabans.core.permission;

import net.serlith.sakurabans.api.model.Actor;
import net.serlith.sakurabans.api.model.PlayerOperator;
import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.*;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

/**
 * {@code exemption.protect-console-punishments}, and {@code exemption.protects-edits} for a
 * punish that replaces an active punishment.
 */
class ProtectedPunishmentsTest extends ServiceTest {

    private static final UUID ADMIN = UUID.fromString("5a0f1c2d-3e4f-4a5b-8c6d-7e8f9a0b1c2d");
    private static final Actor ADMIN_ACTOR = Actor.of(PlayerOperator.of(ADMIN, "Admin"),
            "in-game");
    private static final UUID HELPER = UUID.fromString("6b1a2d3e-4f5a-4b6c-9d7e-8f9a0b1c2d3e");
    private static final Actor HELPER_ACTOR = Actor.of(PlayerOperator.of(HELPER, "Helper"),
            "in-game");

    private FakeOnlinePlayer mod;

    @Override
    protected String configYaml() {
        return "exemption:\n  protect-console-punishments: true\n";
    }

    @BeforeEach
    void staff() {
        final String[] nodes = {Permissions.punish(PunishmentType.BAN),
                Permissions.revoke(PunishmentType.BAN), Permissions.edit(PunishmentType.BAN),
                Permissions.voidPunishment(PunishmentType.BAN),
                Permissions.delete(PunishmentType.BAN)};
        this.mod = this.platform.join(MOD, "Mod", this.home).grant(nodes);
        this.platform.join(ADMIN, "Admin", this.home).grant(nodes)
                .grant(Permissions.exempt(PunishmentType.BAN));
        this.platform.join(HELPER, "Helper", this.home).grant(nodes);
    }

    private Punishment ban(final Actor actor) {
        return ((PunishResult.Success) this.replace(actor)).punishment();
    }

    private PunishResult replace(final Actor actor) {
        return this.service.punish(DraftPunishment.builder(PunishmentType.BAN,
                        PlayerVictim.of(STEVE), actor).reason("by " + actor.operator()).build(),
                PunishOptions.builder().override(OverridePolicy.REPLACE).build()).join();
    }

    private static PunishResult.Failure.Reason reason(final PunishResult result) {
        return ((PunishResult.Failure) result).reason();
    }

    private RevokeResult revoke(final Actor actor, final Punishment punishment) {
        return this.service.revoke(RevocationRequest.builder(
                RevocationTarget.ById.of(punishment.id()), actor).build()).join();
    }

    @Test
    void consolePunishmentsNeedTheOverrideNodeToChange() {
        final Punishment ban = this.ban(CONSOLE);

        Assertions.assertThat(this.revoke(MODERATOR, ban))
                .isInstanceOfSatisfying(RevokeResult.Failure.class, failure -> Assertions
                        .assertThat(failure.reason()).isEqualTo(RevokeResult.Failure.Reason.EXEMPT));
        Assertions.assertThat(this.service.edit(EditRequest.builder(ban.id(),
                        PunishmentEdit.NewReason.of("other"), MODERATOR).build()).join())
                .isInstanceOfSatisfying(EditResult.Failure.class, failure -> Assertions
                        .assertThat(failure.reason()).isEqualTo(EditResult.Failure.Reason.EXEMPT));
        Assertions.assertThat(this.service.voidPunishment(ban.id(), MODERATOR, null).join())
                .isInstanceOf(VoidResult.Failure.class);
        Assertions.assertThat(this.service.expunge(ban.id(), MODERATOR).join())
                .isInstanceOf(ExpungeResult.Failure.class);
        Assertions.assertThat(reason(this.replace(MODERATOR)))
                .isEqualTo(PunishResult.Failure.Reason.PROTECTED);
        Assertions.assertThat(this.service.byId(ban.id()).join().orElseThrow()
                .isActiveAt(this.now.get())).isTrue();

        this.mod.grant(Permissions.CONSOLE_OVERRIDE);
        Assertions.assertThat(this.replace(MODERATOR)).isInstanceOf(PunishResult.Success.class);
    }

    @Test
    void theConsoleChangesItsOwn() {
        final Punishment ban = this.ban(CONSOLE);

        Assertions.assertThat(this.replace(CONSOLE)).isInstanceOf(PunishResult.Success.class);
        Assertions.assertThat(this.service.byId(ban.id()).join().orElseThrow()
                .isActiveAt(this.now.get())).isFalse();
    }

    @Test
    void anotherPlayersPunishmentIsNotConsoleProtected() {
        final Punishment ban = this.ban(HELPER_ACTOR);

        Assertions.assertThat(this.revoke(MODERATOR, ban)).isInstanceOf(RevokeResult.Success.class);
    }

    @Test
    void replacingAsksTheIssuersExemption() {
        this.ban(ADMIN_ACTOR);

        Assertions.assertThat(reason(this.replace(MODERATOR)))
                .as("the admin is exempt from the moderator")
                .isEqualTo(PunishResult.Failure.Reason.PROTECTED);
        Assertions.assertThat(this.replace(ADMIN_ACTOR)).as("their own")
                .isInstanceOf(PunishResult.Success.class);
    }

    @Test
    void replacingPunishmentOfSomeoneNotExemptPasses() {
        final Punishment first = this.ban(HELPER_ACTOR);

        final PunishResult second = this.replace(MODERATOR);

        Assertions.assertThat(second).isInstanceOfSatisfying(PunishResult.Success.class,
                success -> Assertions.assertThat(success.superseded().map(Punishment::id))
                        .contains(first.id()));
    }

}
