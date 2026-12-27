package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.TemplateBuilder;
import net.serlith.sakurabans.core.permission.Permissions;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.UUID;

/** The commands say why a guarded template's punishment can't be changed. */
class TemplateGuardCommandsTest extends CommandTest {

    private static final UUID HELPER = UUID.fromString("7d3e5c1a-2b4f-4e6a-8c9d-0e1f2a3b4c5d");

    @Test
    void revokeAndEditNameTheTemplateGuard() {
        this.known(STEVE, "Steve");
        this.templates.create(TemplateBuilder.preset("vip", PunishmentType.BAN).reason("VIP")
                .permissionRequired(true).build(), CONSOLE).join();
        final Punishment ban = ((PunishResult.Success) this.service.punish(DraftPunishment
                .builder(PunishmentType.BAN, PlayerVictim.of(STEVE), CONSOLE).template("vip")
                .build(), PunishOptions.defaults()).join()).punishment();
        final FakeCommandActor helper = FakeCommandActor.player(HELPER, "Helper",
                staffPermissions()).grant(Permissions.flag(PunishmentType.BAN, "override"),
                Permissions.editOwn(PunishmentType.BAN));

        this.run(helper, "unban Steve");
        this.saidLast(helper, MessageKey.REVOKE_FAILURE_TEMPLATE_PROTECTED);
        this.run(helper, "sb edit " + ban.id() + " reason other");
        this.saidLast(helper, MessageKey.EDIT_FAILURE_TEMPLATE_PROTECTED);
        this.run(helper, "ban Steve -o -r replaced");
        this.saidLast(helper, MessageKey.PUNISH_FAILURE_TEMPLATE_PROTECTED);

        this.run(this.console, "unban Steve");
        Assertions.assertThat(this.punishments.byId(ban.id()).join().orElseThrow()
                .isActiveAt(this.now.get())).as("the console may").isFalse();
    }
}
