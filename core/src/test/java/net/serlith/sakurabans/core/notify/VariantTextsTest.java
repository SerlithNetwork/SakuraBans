package net.serlith.sakurabans.core.notify;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The optional texts of temporary and address punishments: the most specific one a server
 * defines is what staff and players read, and the plain text otherwise.
 */
class VariantTextsTest extends ServiceTest {

    private static final Duration WEEK = Duration.ofDays(7);

    private FakeOnlinePlayer staff;
    private FakeOnlinePlayer bystander;
    private InetAddress banned;

    @Override
    protected String configYaml() {
        return "notifications:\n  public: [ban, mute]\n";
    }

    @BeforeEach
    void fixture() {
        final InetAddress elsewhere = InetAddresses.parseLiteral("198.51.100.1").orElseThrow();
        this.banned = InetAddresses.parseLiteral("203.0.113.7").orElseThrow();
        this.staff = this.platform.join(UUID.randomUUID(), "Staff", elsewhere).grant(
                Permissions.notify(PunishmentType.BAN), Permissions.notify(PunishmentType.MUTE));
        this.bystander = this.platform.join(UUID.randomUUID(), "Bystander", elsewhere);
        this.names.put(STEVE, "Steve");
    }

    /** Defines each key with its own name as the text. */
    private void define(final MessageKey... keys) {
        final Map<String, String> texts = new LinkedHashMap<>();
        for (final MessageKey key : keys) {
            texts.put(key.key(), key.key());
        }
        this.messages.overrides(Map.of(GlobalScope.INSTANCE,
                Map.of(this.messages.defaultLocale(), texts)));
    }

    private void punish(final PunishmentType type, final Victim victim,
            final @Nullable Duration duration) {
        Assertions.assertThat(this.service.punish(DraftPunishment.builder(type, victim, CONSOLE)
                        .reason("xray").duration(duration).build(),
                PunishOptions.builder().build()).join()).isInstanceOf(PunishResult.Success.class);
    }

    private String staffRead() {
        return plain(this.staff.messages().getLast());
    }

    private String playersRead() {
        return plain(this.bystander.messages().getLast());
    }

    @Test
    void undefinedVariantsReadAsThePlainText() {
        this.punish(PunishmentType.BAN, AddressVictim.of(this.banned), WEEK);

        Assertions.assertThat(this.staffRead()).matches(this.saying(MessageKey.NOTIFY_BAN));
        Assertions.assertThat(this.playersRead()).matches(this.saying(MessageKey.BROADCAST_BAN));
    }

    @Test
    void temporaryPunishmentsHaveTheirOwnText() {
        this.define(MessageKey.NOTIFY_BAN_TEMPORARY, MessageKey.BROADCAST_BAN_TEMPORARY);

        this.punish(PunishmentType.BAN, PlayerVictim.of(STEVE), WEEK);

        Assertions.assertThat(this.staffRead()).isEqualTo(MessageKey.NOTIFY_BAN_TEMPORARY.key());
        Assertions.assertThat(this.playersRead())
                .isEqualTo(MessageKey.BROADCAST_BAN_TEMPORARY.key());
    }

    @Test
    void permanentPunishmentsKeepThePlainText() {
        this.define(MessageKey.NOTIFY_BAN_TEMPORARY, MessageKey.NOTIFY_BAN_IP_TEMPORARY);

        this.punish(PunishmentType.BAN, PlayerVictim.of(STEVE), null);

        Assertions.assertThat(this.staffRead()).matches(this.saying(MessageKey.NOTIFY_BAN));
    }

    @Test
    void addressPunishmentsHaveTheirOwnText() {
        this.define(MessageKey.NOTIFY_BAN_IP, MessageKey.BROADCAST_BAN_IP);

        this.punish(PunishmentType.BAN, AddressVictim.of(this.banned), null);

        Assertions.assertThat(this.staffRead()).isEqualTo(MessageKey.NOTIFY_BAN_IP.key());
        Assertions.assertThat(this.playersRead()).isEqualTo(MessageKey.BROADCAST_BAN_IP.key());
    }

    @Test
    void theMostSpecificTextDefinedWins() {
        this.define(MessageKey.NOTIFY_BAN_TEMPORARY, MessageKey.NOTIFY_BAN_IP,
                MessageKey.NOTIFY_BAN_IP_TEMPORARY);

        this.punish(PunishmentType.BAN, AddressVictim.of(this.banned), WEEK);

        Assertions.assertThat(this.staffRead())
                .isEqualTo(MessageKey.NOTIFY_BAN_IP_TEMPORARY.key());
    }

    @Test
    void temporaryAddressPunishmentsReadTheAddressTextBeforeTheTemporaryOne() {
        this.define(MessageKey.NOTIFY_BAN_TEMPORARY, MessageKey.NOTIFY_BAN_IP);

        this.punish(PunishmentType.BAN, AddressVictim.of(this.banned), WEEK);

        Assertions.assertThat(this.staffRead()).isEqualTo(MessageKey.NOTIFY_BAN_IP.key());
    }

    @Test
    void temporaryAddressPunishmentsReadTheTemporaryTextWhenNoAddressTextIsDefined() {
        this.define(MessageKey.NOTIFY_BAN_TEMPORARY);

        this.punish(PunishmentType.BAN, AddressVictim.of(this.banned), WEEK);

        Assertions.assertThat(this.staffRead()).isEqualTo(MessageKey.NOTIFY_BAN_TEMPORARY.key());
    }

    @Test
    void mutesHaveTheSameVariants() {
        this.define(MessageKey.NOTIFY_MUTE_TEMPORARY, MessageKey.BROADCAST_MUTE_IP_TEMPORARY);

        this.punish(PunishmentType.MUTE, PlayerVictim.of(STEVE), WEEK);
        Assertions.assertThat(this.staffRead()).isEqualTo(MessageKey.NOTIFY_MUTE_TEMPORARY.key());
        Assertions.assertThat(this.playersRead()).matches(this.saying(MessageKey.BROADCAST_MUTE));

        this.punish(PunishmentType.MUTE, AddressVictim.of(this.banned), WEEK);
        Assertions.assertThat(this.playersRead())
                .isEqualTo(MessageKey.BROADCAST_MUTE_IP_TEMPORARY.key());
    }
}
