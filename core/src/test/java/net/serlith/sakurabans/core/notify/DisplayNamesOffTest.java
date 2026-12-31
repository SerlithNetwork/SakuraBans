package net.serlith.sakurabans.core.notify;

import net.kyori.adventure.text.Component;
import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.UUID;

/** Without {@code display.use-display-names}, names are shown. */
class DisplayNamesOffTest extends ServiceTest {

    @Test
    void namesAreShownByDefault() {
        final InetAddress elsewhere = InetAddresses.parseLiteral("198.51.100.1").orElseThrow();
        final FakeOnlinePlayer staff = this.platform.join(UUID.randomUUID(), "Staff", elsewhere)
                .grant(Permissions.notify(PunishmentType.WARN));
        this.names.put(STEVE, "Steve");
        this.platform.join(STEVE, "Steve", this.home).displayName(Component.text("~Stevie"));
        this.platform.join(MOD, "Mod", elsewhere).grant(staffPermissions())
                .displayName(Component.text("Captain"));

        Assertions.assertThat(this.service.punish(DraftPunishment.builder(PunishmentType.WARN,
                        PlayerVictim.of(STEVE), MODERATOR).reason("spam").build(),
                PunishOptions.builder().build()).join()).isInstanceOf(PunishResult.Success.class);

        Assertions.assertThat(staff.messages()).singleElement().extracting(ServiceTest::plain)
                .matches(this.saying(MessageKey.NOTIFY_WARN, "silent", "", "operator", "Mod",
                        "victim", "Steve", "reason", "spam"));
    }
}
