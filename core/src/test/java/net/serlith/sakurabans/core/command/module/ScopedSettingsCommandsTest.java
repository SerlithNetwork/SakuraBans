package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.GlobalScope;
import net.serlith.sakurabans.api.model.ServerScope;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.message.MessageKey;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** {@code /sb settings list|reset|publish} with scopes; no scope means global. */
class ScopedSettingsCommandsTest extends CommandTest {

    @Override
    protected String configYaml() {
        return "reasons:\n  default: From the file\n";
    }

    private List<String> lines(final String command) {
        this.console.clear();
        this.run(this.console, command);
        return this.lines(this.console);
    }

    @Test
    void listAndResetNameTheirScope() {
        this.settingsService.change(ServerScope.of("lobby"), Map.of("reasons.default", "Lobby"),
                Set.of(), 0, CONSOLE).join();

        Assertions.assertThat(this.lines("sb settings list")).containsExactly(
                this.line(MessageKey.SETTINGS_LIST_EMPTY, "scope", "global"));
        Assertions.assertThat(this.lines("sb settings list server:lobby")).containsExactly(
                this.line(MessageKey.SETTINGS_LIST_HEADER, "scope", "server:lobby", "count", 1),
                this.line(MessageKey.SETTINGS_LIST_ENTRY, "key", "reasons.default", "file",
                        "From the file", "database", "Lobby"));
        Assertions.assertThat(this.lines("sb settings list --effective")).contains(
                this.line(MessageKey.SETTINGS_EFFECTIVE_HEADER, "scopes",
                        "server:lobby, global"),
                this.line(MessageKey.SETTINGS_EFFECTIVE_ENTRY, "key", "reasons.default",
                        "value", "Lobby", "layer", "server:lobby"),
                this.line(MessageKey.SETTINGS_EFFECTIVE_ENTRY, "key", "lockdown.persist",
                        "value", "true", "layer", "file"));
        Assertions.assertThat(this.lines("sb settings list local")).singleElement().asString()
                .matches(this.holding(MessageKey.COMMAND_CAPTION_SAKURABANS_SCOPE, "input",
                        "local"));

        Assertions.assertThat(this.lines("sb settings reset reasons.default")).containsExactly(
                this.line(MessageKey.SETTINGS_NOT_OVERRIDDEN, "key", "reasons.default",
                        "scope", "global"));
        Assertions.assertThat(this.lines("sb settings reset reasons.default server:lobby"))
                .containsExactly(this.line(MessageKey.SETTINGS_RESET_DONE, "key",
                        "reasons.default", "scope", "server:lobby"));
        Assertions.assertThat(this.config.settings().reasons().defaultReason())
                .isEqualTo("From the file");
    }

    @Test
    void publishShowsTheDiffAndWritesOnConfirm() {
        Assertions.assertThat(this.lines("sb settings publish reasons.default")).containsExactly(
                this.line(MessageKey.SETTINGS_PUBLISH_HEADER, "server", "lobby", "count", 1),
                this.line(MessageKey.SETTINGS_PUBLISH_ENTRY, "key", "reasons.default",
                        "before", this.builtIn("reasons.default"), "after", "From the file"),
                this.line(MessageKey.SETTINGS_PUBLISH_CONFIRM));
        Assertions.assertThat(this.settingsService.overrides()).isEmpty();

        Assertions.assertThat(this.lines("sb settings publish reasons.default --confirm"))
                .last().isEqualTo(this.line(MessageKey.SETTINGS_PUBLISH_DONE, "count", 1,
                        "server", "lobby"));
        Assertions.assertThat(this.settingsService.overrides(GlobalScope.INSTANCE))
                .containsOnlyKeys("reasons.default");
        Assertions.assertThat(this.lines("sb settings publish reasons.default"))
                .containsExactly(this.line(MessageKey.SETTINGS_PUBLISH_NONE, "server", "lobby"));
    }

    @Test
    void publishWithoutKeysPublishesEveryDifferenceOnConfirm() {
        Assertions.assertThat(this.lines("sb settings publish")).contains(
                this.line(MessageKey.SETTINGS_PUBLISH_ENTRY, "key", "reasons.default",
                        "before", this.builtIn("reasons.default"), "after", "From the file"),
                this.line(MessageKey.SETTINGS_PUBLISH_CONFIRM));

        this.run(this.console, "sb settings publish --confirm");
        this.saidLast(this.console, MessageKey.SETTINGS_PUBLISH_DONE, "server", "lobby");
        Assertions.assertThat(this.settingsService.overrides(GlobalScope.INSTANCE))
                .containsKey("reasons.default");
    }
}
