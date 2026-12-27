package net.serlith.sakurabans.core.message;

import net.serlith.sakurabans.core.RecordingLogger;
import net.serlith.sakurabans.core.TestConfig;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;

class MessageTextsTest {

    @TempDir
    Path dir;

    private MessageTexts texts;

    @BeforeEach
    void prepare() throws Exception {
        Files.createDirectories(this.dir.resolve("lang"));
        Files.writeString(this.dir.resolve("lang/en_US.yml"),
                """
                plugin: Plugin
                prefix: '[<plugin>] '
                error:
                  no-permission: '<prefix><danger>Not allowed.</danger>'
                  not-ready: '<prefix><danger>Not ready.</danger>'
                  internal: '<prefix>Failed, <gray>incident <white><id></white> on <server></gray>.'
                  database-timeout: '<prefix><id>'
                settings:
                  not-overridden: '<prefix><key> is not set here.'
                """);
        final RecordingLogger log = new RecordingLogger();
        final MessageService messages = new MessageService(this.dir,
                TestConfig.load(this.dir, "", log), log.logger(), new NetworkTotals());
        messages.load();
        this.texts = new MessageTexts(messages);
    }

    @Test
    void theWholeMessageMatchesWithItsPrefixAndNoMarkup() {
        final Predicate<String> text = this.texts.of(MessageKey.ERROR_NO_PERMISSION);

        Assertions.assertThat(text).accepts("[Plugin] Not allowed.");
        Assertions.assertThat(text).rejects("[Plugin] Not ready.", "Not allowed.",
                "[Plugin] Not allowed. And more.", "Before. [Plugin] Not allowed.");
    }

    @Test
    void placeholdersWithoutValueAreAnyTextAndThoseWithOneAreThatValue() {
        Assertions.assertThat(this.texts.of(MessageKey.ERROR_INTERNAL))
                .accepts("[Plugin] Failed, incident K7Q2 on lobby.",
                        "[Plugin] Failed, incident  on .")
                .rejects("[Plugin] Failed, incident K7Q2 at lobby.");
        Assertions.assertThat(this.texts.of(MessageKey.ERROR_INTERNAL, "id", "K7Q2"))
                .accepts("[Plugin] Failed, incident K7Q2 on lobby.")
                .rejects("[Plugin] Failed, incident K7Q3 on lobby.");
        Assertions.assertThat(this.texts.of(MessageKey.ERROR_INTERNAL, "id", 7, "server",
                "<b>lobby</b>")).accepts("[Plugin] Failed, incident 7 on <b>lobby</b>.");
    }

    @Test
    void valuesForPlaceholdersTheMessageLacksFail() {
        Assertions.assertThatThrownBy(() -> this.texts.of(MessageKey.ERROR_NO_PERMISSION,
                "id", "K7Q2")).isInstanceOf(AssertionError.class)
                .hasMessageContaining("error.no-permission has no <id>");
    }

    @Test
    void partsAreFoundInsideAnotherText() {
        Assertions.assertThat(this.texts.part(MessageKey.ERROR_INTERNAL, "id", "K7Q2"))
                .accepts("Told: [Plugin] Failed, incident K7Q2 on lobby. Twice.")
                .rejects("Told: [Plugin] Failed, incident K7Q3 on lobby.");
    }

    @Test
    void placeholdersNamedLikeMarkupAreStillPlaceholders() {
        Assertions.assertThat("[Plugin] web.url is not set here.")
                .matches(this.texts.of(MessageKey.SETTINGS_NOT_OVERRIDDEN))
                .matches(this.texts.of(MessageKey.SETTINGS_NOT_OVERRIDDEN, "key", "web.url"))
                .doesNotMatch(this.texts.of(MessageKey.SETTINGS_NOT_OVERRIDDEN, "key", "other"));
    }

    @Test
    void theTextNeedsEveryPlaceholder() {
        Assertions.assertThat(this.texts.text(MessageKey.ERROR_INTERNAL, "id", "K7Q2",
                "server", "lobby")).isEqualTo("[Plugin] Failed, incident K7Q2 on lobby.");
        Assertions.assertThatThrownBy(() -> this.texts.text(MessageKey.ERROR_INTERNAL,
                "id", "K7Q2")).isInstanceOf(AssertionError.class);
    }

    @Test
    void messagesOfPlaceholdersOnlyNeedValues() {
        Assertions.assertThatThrownBy(() -> this.texts.of(MessageKey.ERROR_DATABASE_TIMEOUT))
                .isInstanceOf(AssertionError.class).hasMessageContaining("placeholders only");
        Assertions.assertThat(this.texts.of(MessageKey.ERROR_DATABASE_TIMEOUT, "id", "K7Q2"))
                .accepts("[Plugin] K7Q2").rejects("[Plugin] K7Q3");
    }
}
