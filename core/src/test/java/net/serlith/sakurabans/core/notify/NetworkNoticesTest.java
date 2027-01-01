package net.serlith.sakurabans.core.notify;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.enforce.LoginDecision;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.AdminResult;
import net.serlith.sakurabans.core.model.LoginAttempt;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.sync.SyncPacket;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * {@code notifications.network-broadcasts} and {@code notifications.network-staff-notices}:
 * what another server issued or noticed is told here only when they say so.
 */
class NetworkNoticesTest extends ServiceTest {

    private static final String BROADCASTS = "notifications.network-broadcasts";
    private static final String STAFF_NOTICES = "notifications.network-staff-notices";

    private FakeOnlinePlayer staff;
    private FakeOnlinePlayer bystander;

    @Override
    protected String configYaml() {
        return "notifications:\n  public: [ban]\n";
    }

    @BeforeEach
    void fixture() {
        final InetAddress elsewhere = InetAddresses.parseLiteral("198.51.100.1").orElseThrow();
        this.staff = this.platform.join(UUID.randomUUID(), "Staff", elsewhere).grant(
                Permissions.notify(PunishmentType.BAN), Permissions.NOTIFY_ATTEMPT_JOIN);
        this.bystander = this.platform.join(UUID.randomUUID(), "Bystander", elsewhere);
        this.names.put(STEVE, "Steve");
    }

    private void turnOff(final String... keys) {
        final Map<String, Object> values = new LinkedHashMap<>();
        for (final String key : keys) {
            values.put(key, false);
        }
        Assertions.assertThat(this.settingsService.change(GlobalScope.INSTANCE, values, Set.of(),
                this.settingsService.version(GlobalScope.INSTANCE), CONSOLE).join())
                .isInstanceOf(AdminResult.Ok.class);
    }

    private Punishment ban(final Visibility visibility) {
        return ((PunishResult.Success) this.service.punish(DraftPunishment.builder(
                        PunishmentType.BAN, PlayerVictim.of(STEVE), CONSOLE).reason("xray")
                .build(), PunishOptions.builder().visibility(visibility).build()).join())
                .punishment();
    }

    /** A ban as it arrives from another instance: made quietly here, then announced. */
    private void bannedElsewhere() {
        this.notifications.created(this.ban(Visibility.QUIET), Visibility.NORMAL,
                NotificationService.Origin.OTHER_INSTANCE);
    }

    private static List<String> texts(final FakeOnlinePlayer player) {
        return player.messages().stream().map(ServiceTest::plain).toList();
    }

    private List<SyncPacket.StaffNoticePacket> notices() {
        return this.published.stream()
                .filter(SyncPacket.StaffNoticePacket.class::isInstance)
                .map(SyncPacket.StaffNoticePacket.class::cast)
                .toList();
    }

    @Test
    void bothAreOnUnlessTurnedOff() {
        this.bannedElsewhere();

        Assertions.assertThat(texts(this.staff)).singleElement()
                .matches(this.saying(MessageKey.NOTIFY_BAN));
        Assertions.assertThat(texts(this.bystander)).singleElement()
                .matches(this.saying(MessageKey.BROADCAST_BAN));
    }

    @Test
    void withoutNetworkBroadcastsPlayersAreNotToldOfOtherServers() {
        this.turnOff(BROADCASTS);

        this.bannedElsewhere();

        Assertions.assertThat(this.bystander.messages()).isEmpty();
        Assertions.assertThat(texts(this.staff)).singleElement()
                .matches(this.saying(MessageKey.NOTIFY_BAN));
    }

    @Test
    void withoutNetworkStaffNoticesStaffReadThePublicLine() {
        this.turnOff(STAFF_NOTICES);
        final int console = this.platform.consoleMessages().size();

        this.bannedElsewhere();

        Assertions.assertThat(texts(this.staff)).singleElement()
                .matches(this.saying(MessageKey.BROADCAST_BAN));
        Assertions.assertThat(texts(this.bystander)).hasSize(1);
        Assertions.assertThat(this.platform.consoleMessages()).hasSize(console);
    }

    @Test
    void withoutBothNothingOfOtherServersIsTold() {
        this.turnOff(BROADCASTS, STAFF_NOTICES);

        this.bannedElsewhere();

        Assertions.assertThat(this.staff.messages()).isEmpty();
        Assertions.assertThat(this.bystander.messages()).isEmpty();
    }

    @Test
    void whatIsIssuedHereIsAlwaysTold() {
        this.turnOff(BROADCASTS, STAFF_NOTICES);

        this.ban(Visibility.NORMAL);

        Assertions.assertThat(texts(this.staff)).singleElement()
                .matches(this.saying(MessageKey.NOTIFY_BAN));
        Assertions.assertThat(texts(this.bystander)).singleElement()
                .matches(this.saying(MessageKey.BROADCAST_BAN));
    }

    @Test
    void attemptNoticesStayHereWithoutNetworkStaffNotices() {
        this.turnOff(STAFF_NOTICES);
        this.ban(Visibility.QUIET);
        this.afterTheBanHold();

        Assertions.assertThat(this.loginGate.check(new LoginAttempt(STEVE, "Steve", this.home,
                null)).join()).isInstanceOf(LoginDecision.Denied.class);

        Assertions.assertThat(texts(this.staff)).singleElement()
                .matches(this.saying(MessageKey.NOTIFY_ATTEMPT_JOIN, "name", "Steve"));
        Assertions.assertThat(this.notices()).isEmpty();
    }

    @Test
    void attemptNoticesOfOtherServersAreNotShownWithoutNetworkStaffNotices() {
        final Punishment ban = this.ban(Visibility.QUIET);
        final SyncPacket packet = new SyncPacket.JoinAttemptPacket(ban.id(), STEVE, "Steve", null);

        this.turnOff(STAFF_NOTICES);
        this.syncReceiver().handle(packet).join();
        Assertions.assertThat(this.staff.messages()).isEmpty();
    }
}
