package net.serlith.sakurabans.core.command.module;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.permission.Permissions;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/** {@code --scope} on the lookups: what applies on that scope, the scopes above it included. */
class ScopeFilterCommandsTest extends CommandTest {

    @BeforeEach
    void punishments() {
        this.known(STEVE, "Steve");
        this.network("survival", "creative");
        this.run(this.console, "warn Steve -g -r everywhere");
        this.run(this.console, "warn Steve --server survival -r survival-only");
        this.run(this.console, "warn Steve --category survival-games -r survival-games");
        this.run(this.console, "warn Steve --server creative -r creative-only");
        this.run(this.console, "ban Steve --server creative -r creative-ban");
        this.console.clear();
    }

    private static List<String> clicks(final Component component) {
        final List<String> commands = new ArrayList<>();
        final ClickEvent<?> click = component.clickEvent();
        if (click != null && click.payload() instanceof ClickEvent.Payload.Text text) {
            commands.add(text.value());
        }
        component.children().forEach(child -> commands.addAll(clicks(child)));
        return commands;
    }

    private void listed(final int total, final String... reasons) {
        final String all = String.join("\n", this.console.texts());
        Assertions.assertThat(this.console.texts()).hasSize(total + 1);
        if (reasons.length > 0) {
            Assertions.assertThat(all).contains(List.of(reasons));
        }
        this.console.clear();
    }

    @Test
    void historyShowsWhatAppliesOnTheScope() {
        this.run(this.console, "history Steve");
        this.listed(5);

        // Another server's categories are those scopes.categories gives it here: none.
        this.run(this.console, "history Steve --scope server:survival");
        this.listed(2, "everywhere", "survival-only");

        this.run(this.console, "history Steve --scope category:survival-games");
        this.listed(2, "everywhere", "survival-games");

        this.run(this.console, "history Steve --scope global");
        this.listed(1, "everywhere");
    }

    @Test
    void warnsStaffHistoryAndListsTakeIt() {
        this.run(this.console, "warns Steve --scope server:creative");
        this.listed(2, "everywhere", "creative-only");

        this.run(this.console, "staffhistory console --scope server:creative");
        this.listed(3, "everywhere", "creative-only", "creative-ban");

        this.run(this.console, "warnlist --scope server:survival");
        this.listed(2, "everywhere", "survival-only");

        this.run(this.console, "banlist --scope server:survival");
        this.saidLast(this.console, MessageKey.LIST_EMPTY);
    }

    @Test
    void checksTakeIt() {
        this.run(this.console, "checkban Steve --scope server:survival");
        this.saidLast(this.console, MessageKey.CHECK_NONE, "name", "Steve");
        this.console.clear();

        this.run(this.console, "checkban Steve --scope server:creative");
        this.listed(1, "creative-ban");
    }

    @Test
    void arrowsKeepTheScope() {
        for (int i = 0; i < 12; i++) {
            this.run(this.console, "warn Steve --server survival -r more-" + i);
        }
        this.console.clear();

        this.run(this.console, "history Steve 1 --scope server:survival");

        Assertions.assertThat(clicks(this.console.components().getLast()))
                .containsExactly("/history Steve 2 --scope server:survival");
    }

    @Test
    void checksHavePages() {
        for (int i = 0; i < 9; i++) {
            this.run(this.console, "warn Steve --server survival -r more-" + i);
        }
        this.console.clear();

        this.run(this.console, "checkwarn Steve --scope server:survival");
        Assertions.assertThat(clicks(this.console.components().getLast()))
                .containsExactly("/checkwarn Steve 2 --scope server:survival");
        this.console.clear();

        // Ten of all thirteen on the first page: the second has the three oldest.
        this.run(this.console, "checkwarn Steve 2");
        Assertions.assertThat(String.join("\n", this.console.texts()))
                .contains("everywhere", "survival-only", "survival-games")
                .doesNotContain("more-");
        Assertions.assertThat(clicks(this.console.components().getLast()))
                .containsExactly("/checkwarn Steve 1");
    }

    @Test
    void ownWarningsTakePagesAndScopesWithoutTarget() {
        for (int i = 0; i < 9; i++) {
            this.run(this.console, "warn Steve --server survival -r more-" + i);
        }
        final FakeCommandActor steve = FakeCommandActor.player(STEVE, "Steve",
                Permissions.LIST_WARNS_SELF);

        this.run(steve, "warns");
        Assertions.assertThat(clicks(steve.components().getLast())).containsExactly("/warns 2");
        steve.clear();

        this.run(steve, "warns 2");
        Assertions.assertThat(String.join("\n", steve.texts()))
                .contains("everywhere", "survival-only").doesNotContain("more-");
        steve.clear();

        this.run(steve, "warns --scope server:creative");
        Assertions.assertThat(String.join("\n", steve.texts()))
                .contains("everywhere", "creative-only").doesNotContain("survival-only");
        steve.clear();

        this.run(steve, "warns 1 --scope server:survival");
        Assertions.assertThat(clicks(steve.components().getLast()))
                .containsExactly("/warns 2 --scope server:survival");
        steve.clear();

        // Naming someone still needs the permission for it.
        this.run(steve, "warns Alex");
        this.saidLast(steve, MessageKey.ERROR_NO_PERMISSION);
    }

    @Test
    void namesOfDigitsAreTargetsInQuotes() {
        this.known(ALEX, "12345");
        this.run(this.console, "warn \"12345\" -g -r digits");
        this.console.clear();

        this.run(this.console, "warns \"12345\"");

        Assertions.assertThat(String.join("\n", this.console.texts())).contains("digits");
    }
}
