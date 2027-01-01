package net.serlith.sakurabans.core.command;

import net.serlith.sakurabans.api.model.GlobalScope;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** A message whose text is blank is turned off: nobody is sent an empty line. */
class EmptyMessagesTest extends CommandTest {

    private FakeOnlinePlayer staff;
    private FakeOnlinePlayer bystander;

    @Override
    protected String configYaml() {
        return "notifications:\n  public: [ban, mute]\n";
    }

    @BeforeEach
    void fixture() {
        final var elsewhere = InetAddresses.parseLiteral("198.51.100.1").orElseThrow();
        this.staff = this.platform.join(UUID.randomUUID(), "Staff", elsewhere).grant(
                Permissions.notify(PunishmentType.BAN), Permissions.notify(PunishmentType.MUTE));
        this.bystander = this.platform.join(UUID.randomUUID(), "Bystander", elsewhere);
        this.known(STEVE, "Steve");
    }

    private void blank(final String text, final MessageKey... keys) {
        final Map<String, String> texts = new LinkedHashMap<>();
        for (final MessageKey key : keys) {
            texts.put(key.key(), text);
        }
        this.messages.overrides(Map.of(GlobalScope.INSTANCE,
                Map.of(this.messages.defaultLocale(), texts)));
    }

    private long bans() {
        return this.service.count(PunishmentQuery.builder().types(PunishmentType.BAN).build())
                .join();
    }

    @Test
    void blankStaffNoticesReachNobody() {
        this.blank("", MessageKey.NOTIFY_BAN);

        this.run(this.console, "ban Steve -r griefing");

        Assertions.assertThat(this.bans()).isOne();
        Assertions.assertThat(this.staff.messages()).isEmpty();
        Assertions.assertThat(this.bystander.messages()).hasSize(1);
    }

    @Test
    void blankPublicLinesReachNobody() {
        this.blank("  ", MessageKey.BROADCAST_BAN);

        this.run(this.console, "ban Steve -r griefing");

        Assertions.assertThat(this.bystander.messages()).isEmpty();
        Assertions.assertThat(this.staff.messages()).hasSize(1);
    }

    @Test
    void blankRepliesAreNotSent() {
        this.blank("", MessageKey.PUNISH_BAN);

        this.run(this.console, "ban Steve -r griefing");

        Assertions.assertThat(this.bans()).isOne();
        Assertions.assertThat(this.console.components()).isEmpty();
    }

    @Test
    void blankMessagesToTheVictimAreNotSent() {
        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", this.home);
        this.blank("", MessageKey.VICTIM_MUTED, MessageKey.VICTIM_MUTED_TEMPORARY,
                MessageKey.BROADCAST_MUTE);

        this.run(this.console, "mute Steve -r spam");

        Assertions.assertThat(steve.messages()).isEmpty();
    }

    @Test
    void otherMessagesAreSentAsBefore() {
        this.run(this.console, "ban Steve -r griefing");

        Assertions.assertThat(this.console.components()).isNotEmpty();
        Assertions.assertThat(this.staff.messages()).hasSize(1);
        Assertions.assertThat(this.bystander.messages()).hasSize(1);
    }
}
