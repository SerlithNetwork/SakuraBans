package net.serlith.sakurabans.core.command.module;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.message.MessageKey;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** {@code /alts} is paged like the other lists. */
class AltsPagesTest extends CommandTest {

    private static final int ALTS = 12;

    @BeforeEach
    void alts() {
        this.known(STEVE, "Steve");
        for (int i = 1; i <= ALTS; i++) {
            this.players.recordConnection(new UUID(7, i), "Alt" + i, this.now.get(), this.home,
                    null).join();
        }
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
    void theFirstPageShowsTenAltsAndAnArrowToTheNext() {
        this.run(this.console, "alts Steve");

        final List<String> texts = this.console.texts();
        Assertions.assertThat(texts.getFirst()).matches(this.saying(MessageKey.ALTS_HEADER,
                "name", "Steve", "count", 12, "strictness", "normal", "page", 1, "pages", 2));
        Assertions.assertThat(texts).hasSize(12);
        Assertions.assertThat(texts.subList(1, 11)).allMatch(text -> text.contains("Alt"));
        Assertions.assertThat(texts.getLast())
                .matches(this.saying(MessageKey.LIST_FOOTER, "page", 1, "pages", 2));
        Assertions.assertThat(clicks(this.console.components().getLast()))
                .containsExactly("/alts Steve 2");
    }

    @Test
    void pageNumberTakesTheRest() {
        this.run(this.console, "alts Steve 2");

        final List<String> texts = this.console.texts();
        Assertions.assertThat(texts.getFirst()).matches(this.saying(MessageKey.ALTS_HEADER,
                "count", 12, "strictness", "normal", "page", 2, "pages", 2));
        Assertions.assertThat(texts).hasSize(4);
        Assertions.assertThat(clicks(this.console.components().getLast()))
                .containsExactly("/alts Steve 1");

        final List<String> first = new ArrayList<>();
        this.console.clear();
        this.run(this.console, "alts Steve");
        first.addAll(this.console.texts().subList(1, 11));
        Assertions.assertThat(first).as("no alt on both pages")
                .doesNotContainAnyElementsOf(texts.subList(1, 3));
    }

    @Test
    void anAddressIsPagedWithTheAddressAsTyped() {
        this.run(this.console, "alts 203.0.113.7 2");

        Assertions.assertThat(this.console.texts().getFirst()).matches(this.saying(
                MessageKey.ALTS_ADDRESS_HEADER, "count", 13, "page", 2, "pages", 2));
        Assertions.assertThat(clicks(this.console.components().getLast()))
                .containsExactly("/alts 203.0.113.7 1");
    }

    @Test
    void pageFollowsStrictnessAndArrowsKeepIt() {
        this.run(this.console, "alts Steve stern 2");

        Assertions.assertThat(this.console.texts().getFirst()).matches(this.saying(
                MessageKey.ALTS_HEADER, "count", 12, "strictness", "stern", "page", 2,
                "pages", 2));
        Assertions.assertThat(clicks(this.console.components().getLast()))
                .containsExactly("/alts Steve stern 1");
    }

    @Test
    void pageBeyondTheLastSaysHowManyThereAre() {
        this.run(this.console, "alts Steve 9");

        Assertions.assertThat(this.console.texts()).hasSize(1);
        this.saidLast(this.console, MessageKey.LIST_NO_SUCH_PAGE, "pages", 2);
    }
}
