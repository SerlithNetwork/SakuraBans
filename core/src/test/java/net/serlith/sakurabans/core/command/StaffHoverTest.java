package net.serlith.sakurabans.core.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.serlith.sakurabans.api.model.GlobalScope;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** {@code <staffhover:'text'>}: a hover only readers with {@code sakurabans.hover} get. */
class StaffHoverTest extends CommandTest {

    private FakeOnlinePlayer staff;
    private FakeOnlinePlayer trusted;
    private FakeOnlinePlayer bystander;

    @Override
    protected String configYaml() {
        return "notifications:\n  public: [ban]\n";
    }

    @BeforeEach
    void fixture() {
        final var elsewhere = InetAddresses.parseLiteral("198.51.100.1").orElseThrow();
        this.staff = this.platform.join(UUID.randomUUID(), "Staff", elsewhere)
                .grant(Permissions.notify(PunishmentType.BAN));
        this.trusted = this.platform.join(UUID.randomUUID(), "Trusted", elsewhere)
                .grant(Permissions.notify(PunishmentType.BAN), Permissions.HOVER);
        this.bystander = this.platform.join(UUID.randomUUID(), "Bystander", elsewhere);
        this.known(STEVE, "Steve");
        final String text = "<staffhover:'by <operator>'>shown <victim></staffhover>";
        this.messages.overrides(Map.of(GlobalScope.INSTANCE, Map.of(
                this.messages.defaultLocale(), Map.of(MessageKey.NOTIFY_BAN.key(), text,
                        MessageKey.BROADCAST_BAN.key(), text, MessageKey.PUNISH_BAN.key(), text))));
    }

    private static List<String> hovers(final Component message) {
        final List<String> hovers = new ArrayList<>();
        final Deque<Component> open = new ArrayDeque<>(List.of(message));
        while (!open.isEmpty()) {
            final Component next = open.pop();
            final HoverEvent<?> hover = next.hoverEvent();
            if (hover != null && hover.value() instanceof Component text) {
                hovers.add(ServiceTest.plain(text));
            }
            open.addAll(next.children());
        }
        return hovers;
    }

    @Test
    void theNodeShowsTheHoverInNotices() {
        this.run(this.console, "ban Steve -r griefing");

        Assertions.assertThat(this.trusted.messages()).singleElement()
                .satisfies(message -> {
                    Assertions.assertThat(ServiceTest.plain(message)).isEqualTo("shown Steve");
                    Assertions.assertThat(hovers(message)).isNotEmpty()
                            .containsOnly("by " + this.consoleName());
                });
    }

    @Test
    void withoutTheNodeTheTextIsPlain() {
        this.run(this.console, "ban Steve -r griefing");

        for (final FakeOnlinePlayer reader : List.of(this.staff, this.bystander)) {
            Assertions.assertThat(reader.messages()).singleElement().satisfies(message -> {
                Assertions.assertThat(ServiceTest.plain(message)).isEqualTo("shown Steve");
                Assertions.assertThat(hovers(message)).isEmpty();
            });
        }
    }

    @Test
    void publicLinesShowItToThoseWithTheNode() {
        this.bystander.grant(Permissions.HOVER);

        this.run(this.console, "ban Steve -r griefing");

        Assertions.assertThat(this.bystander.messages()).singleElement()
                .satisfies(message -> Assertions.assertThat(hovers(message)).isNotEmpty());
    }

    @Test
    void repliesFollowTheSendersNode() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod", staffPermissions());
        this.run(mod, "ban Steve -r griefing");
        Assertions.assertThat(mod.components()).isNotEmpty()
                .allSatisfy(reply -> Assertions.assertThat(hovers(reply)).isEmpty());

        this.run(this.console, "unban Steve");
        mod.clear();
        mod.grant(Permissions.HOVER);
        this.run(mod, "ban Steve -r again");
        Assertions.assertThat(mod.components()).isNotEmpty()
                .anySatisfy(reply -> Assertions.assertThat(hovers(reply)).isNotEmpty());
    }
}
