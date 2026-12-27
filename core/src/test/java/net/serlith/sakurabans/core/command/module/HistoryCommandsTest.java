package net.serlith.sakurabans.core.command.module;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.permission.Permissions;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

class HistoryCommandsTest extends CommandTest {

    @BeforeEach
    void steve() {
        this.known(STEVE, "Steve");
        this.known(ALEX, "Alex");
    }

    private void warns(final int count) {
        for (int i = 1; i <= count; i++) {
            this.run(this.console, "warn Steve -r reason-" + i);
        }
        this.console.clear();
    }

    private static List<String> clicks(final Component component) {
        final List<String> commands = new ArrayList<>();
        collect(component, commands);
        return commands;
    }

    private static void collect(final Component component, final List<String> commands) {
        final ClickEvent<?> click = component.clickEvent();
        if (click != null && click.payload() instanceof ClickEvent.Payload.Text text) {
            commands.add(text.value());
        }
        component.children().forEach(child -> collect(child, commands));
    }

    @Test
    void emptyHistoriesSaySo() {
        this.run(this.console, "history Steve");

        Assertions.assertThat(this.console.texts())
                .containsExactly(this.rendered(MessageKey.LIST_EMPTY));
    }

    @Test
    void onePageHasNoFooter() {
        this.warns(3);

        this.run(this.console, "history Steve");

        Assertions.assertThat(this.console.texts()).hasSize(4);
        Assertions.assertThat(this.console.texts().getFirst()).isEqualTo(this.rendered(
                MessageKey.HISTORY_HEADER, "name", "Steve", "total", 3, "page", 1, "pages", 1));
        Assertions.assertThat(this.console.texts().get(1)).matches(this.saying(
                MessageKey.LIST_ENTRY, "type", this.rendered(MessageKey.TYPE_WARN), "reason",
                "reason-3"));
    }

    @Test
    void manyPagesGetClickableArrows() {
        this.warns(25);

        this.run(this.console, "history Steve 2");

        final List<String> texts = this.console.texts();
        Assertions.assertThat(texts.getFirst()).matches(this.saying(MessageKey.HISTORY_HEADER,
                "total", 25, "page", 2, "pages", 3));
        Assertions.assertThat(texts).hasSize(12);
        Assertions.assertThat(texts.getLast())
                .matches(this.saying(MessageKey.LIST_FOOTER, "page", 2, "pages", 3));
        Assertions.assertThat(clicks(this.console.components().getLast()))
                .containsExactly("/history Steve 1", "/history Steve 3");

        this.console.clear();
        this.run(this.console, "history Steve 3");
        Assertions.assertThat(clicks(this.console.components().getLast()))
                .containsExactly("/history Steve 2");
        this.console.clear();
        this.run(this.console, "history Steve 9");
        this.saidLast(this.console, MessageKey.LIST_NO_SUCH_PAGE, "pages", 3);
    }

    @Test
    void listsShowActivePunishmentsOfEveryone() {
        this.run(this.console, "ban Steve -r one");
        this.run(this.console, "ban Alex -r two 1h");
        this.platform.join(ALEX, "Alex", this.home);
        this.run(this.console, "kick Alex -r three");
        this.console.clear();

        this.run(this.console, "banlist");

        Assertions.assertThat(this.console.texts()).hasSize(3);
        Assertions.assertThat(this.console.texts().getFirst())
                .matches(this.saying(MessageKey.LIST_HEADER_BANLIST, "total", 2));
    }

    @Test
    void kicksAreInstantEndedEntriesWithNoLength() {
        this.platform.join(STEVE, "Steve", this.home);
        this.run(this.console, "ban Steve -r stays");
        // The ban sent them away; a kick needs them online.
        this.platform.join(STEVE, "Steve", this.home);
        this.run(this.console, "kick Steve -r bye");
        this.console.clear();

        this.run(this.console, "history Steve");

        final List<String> texts = this.console.texts();
        Assertions.assertThat(texts).hasSize(3);
        final String permanent = this.rendered(MessageKey.TIME_PERMANENT);
        Assertions.assertThat(texts.get(1)).matches(this.saying(MessageKey.LIST_ENTRY_INSTANT,
                "status", this.rendered(MessageKey.LIST_STATUS_INSTANT), "type",
                this.rendered(MessageKey.TYPE_KICK), "victim", "Steve", "operator",
                this.consoleName(), "reason", "bye"))
                .doesNotContain(permanent);
        Assertions.assertThat(texts.get(2)).matches(this.saying(MessageKey.LIST_ENTRY,
                "status", this.rendered(MessageKey.LIST_STATUS_ACTIVE), "type",
                this.rendered(MessageKey.TYPE_BAN), "victim", "Steve", "operator",
                this.consoleName(), "duration", permanent));
    }

    @Test
    void staffHistoryByOperatorAndConsole() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.punish(PunishmentType.KICK));
        this.known(MOD, "Mod");
        this.platform.join(STEVE, "Steve", this.home);
        this.platform.join(ALEX, "Alex", this.home);
        this.run(mod, "kick Steve -r spam");
        this.run(this.console, "kick Alex -r spam");
        this.console.clear();

        this.run(this.console, "staffhistory Mod");
        Assertions.assertThat(this.console.texts()).hasSize(2);
        Assertions.assertThat(this.console.texts().get(1)).contains("Steve");

        this.console.clear();
        this.run(this.console, "staffhistory console");
        Assertions.assertThat(this.console.texts().get(1)).contains("Alex");
    }

    @Test
    void warnsOfOneselfNeedTheSelfPermission() {
        this.warns(1);
        final FakeCommandActor steve = FakeCommandActor.player(STEVE, "Steve",
                Permissions.LIST_WARNS_SELF);

        this.run(steve, "warns");
        Assertions.assertThat(steve.texts().getFirst()).matches(
                this.saying(MessageKey.WARNS_HEADER, "name", "Steve", "total", 1));

        this.run(steve, "warns Alex");
        this.saidLast(steve, MessageKey.ERROR_NO_PERMISSION);
    }

    @Test
    void warnsWithoutTargetExplainsWhoMayUseIt() {
        final FakeCommandActor steve = FakeCommandActor.player(STEVE, "Steve",
                Permissions.LIST_WARNS);

        this.run(steve, "warns");
        Assertions.assertThat(steve.last())
                .matches(this.holding(MessageKey.COMMAND_CAPTION_EXCEPTION_NO_PERMISSION));

        this.run(this.console, "warns");
        this.saidLast(this.console, MessageKey.COMMAND_PLAYERS_ONLY);
    }
}
