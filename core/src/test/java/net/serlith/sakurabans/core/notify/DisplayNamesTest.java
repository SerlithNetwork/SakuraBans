package net.serlith.sakurabans.core.notify;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.*;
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
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

/**
 * {@code display.use-display-names}: notices and public lines show the display name of the
 * victim and of the operator while they are on this server.
 */
class DisplayNamesTest extends ServiceTest {

    private static final String STEVE_SHOWN = "~Stevie";
    private static final String MOD_SHOWN = "Captain";

    private FakeOnlinePlayer staff;
    private FakeOnlinePlayer bystander;
    private InetAddress elsewhere;

    @Override
    protected String configYaml() {
        return "display:\n  use-display-names: true\nnotifications:\n  public: [warn]\n";
    }

    @BeforeEach
    void fixture() {
        this.elsewhere = InetAddresses.parseLiteral("198.51.100.1").orElseThrow();
        this.staff = this.platform.join(UUID.randomUUID(), "Staff", this.elsewhere)
                .grant(Permissions.notify(PunishmentType.WARN));
        this.bystander = this.platform.join(UUID.randomUUID(), "Bystander", this.elsewhere);
        this.names.put(STEVE, "Steve");
    }

    private void bothOnline() {
        this.platform.join(STEVE, "Steve", this.home)
                .displayName(Component.text(STEVE_SHOWN, NamedTextColor.GOLD));
        this.platform.join(MOD, "Mod", this.elsewhere).grant(staffPermissions())
                .displayName(Component.text(MOD_SHOWN, NamedTextColor.AQUA));
    }

    private Punishment warn(final Victim victim) {
        return ((PunishResult.Success) this.service.punish(DraftPunishment.builder(
                        PunishmentType.WARN, victim, MODERATOR).reason("spam").build(),
                PunishOptions.builder().build()).join()).punishment();
    }

    private static List<String> texts(final FakeOnlinePlayer player) {
        return player.messages().stream().map(ServiceTest::plain).toList();
    }

    @Test
    void noticesAndPublicLinesShowDisplayNames() {
        this.bothOnline();

        this.warn(PlayerVictim.of(STEVE));

        Assertions.assertThat(texts(this.staff)).singleElement().matches(this.saying(
                MessageKey.NOTIFY_WARN, "silent", "", "operator", MOD_SHOWN, "victim",
                STEVE_SHOWN, "reason", "spam"));
        Assertions.assertThat(texts(this.bystander)).singleElement().isEqualTo(this.rendered(
                MessageKey.BROADCAST_WARN, "victim", STEVE_SHOWN, "operator", MOD_SHOWN,
                "reason", "spam"));
    }

    @Test
    void theDisplayNameKeepsItsOwnStyle() {
        this.bothOnline();

        this.warn(PlayerVictim.of(STEVE));

        Assertions.assertThat(this.staff.messages()).singleElement()
                .satisfies(message -> Assertions.assertThat(colored(message, STEVE_SHOWN))
                        .isEqualTo(NamedTextColor.GOLD));
    }

    private static @Nullable TextColor colored(final Component message,
            final String text) {
        final Deque<Component> open = new ArrayDeque<>(List.of(message));
        while (!open.isEmpty()) {
            final Component next = open.pop();
            if (next instanceof TextComponent shown
                    && shown.content().equals(text)) {
                return shown.color();
            }
            open.addAll(next.children());
        }
        return null;
    }

    @Test
    void whoIsNotOnThisServerKeepsTheName() {
        this.warn(PlayerVictim.of(STEVE));

        Assertions.assertThat(texts(this.staff)).singleElement().matches(this.saying(
                MessageKey.NOTIFY_WARN, "silent", "", "operator", "Mod", "victim", "Steve",
                "reason", "spam"));
    }

    @Test
    void theOneWhoLiftsItIsShownByDisplayName() {
        this.bothOnline();
        final Punishment warning = this.warn(PlayerVictim.of(STEVE));

        this.service.revoke(RevocationRequest.builder(RevocationTarget.ById.of(warning.id()),
                MODERATOR).build()).join();

        Assertions.assertThat(texts(this.staff)).last().matches(this.saying(
                MessageKey.NOTIFY_UNWARN, "silent", "", "revoker", MOD_SHOWN, "victim",
                STEVE_SHOWN));
    }

    @Test
    void victimsWithAnAddressKeepItBesideTheDisplayName() {
        this.bothOnline();
        this.staff.grant(Permissions.VIEW_IPS);

        this.warn(CompositeVictim.of(STEVE, this.home));

        Assertions.assertThat(texts(this.staff)).singleElement().matches(this.saying(
                MessageKey.NOTIFY_WARN, "silent", "", "operator", MOD_SHOWN, "victim",
                STEVE_SHOWN + " (" + this.home.getHostAddress() + ")", "reason", "spam"));
        // The public line shows no part of the address, as without display names.
        Assertions.assertThat(texts(this.bystander)).singleElement()
                .asString().contains(STEVE_SHOWN).doesNotContain(this.home.getHostAddress());
    }
}
