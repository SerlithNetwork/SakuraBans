package net.serlith.sakurabans.core.message;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class MessageKeyTest {

    // These mirror the caption keys of the Cloud library, which keeps its underscores.
    private static final Set<String> CLOUD_CAPTION_KEYS = Set.of(
            "command.caption.exception.invalid_syntax",
            "command.caption.exception.invalid_argument",
            "command.caption.exception.no_such_command",
            "command.caption.exception.no_permission",
            "command.caption.exception.invalid_sender",
            "command.caption.exception.invalid_sender_list",
            "command.caption.argument.parse.failure.flag.duplicate_flag",
            "command.caption.argument.parse.failure.flag.no_flag_started",
            "command.caption.argument.parse.failure.flag.missing_argument",
            "command.caption.argument.parse.failure.flag.no_permission");

    private final Map<String, String> english = LangLoader.builtIn();

    @Test
    void everyKeyExistsInEnglish() {
        assertThat(this.english.keySet())
                .containsAll(MessageKey.all().stream().map(MessageKey::key).toList());
    }

    @Test
    void englishHasNoUnknownKeys() {
        final Set<String> known =
                MessageKey.all().stream().map(MessageKey::key).collect(Collectors.toSet());

        assertThat(this.english.keySet()).allMatch(known::contains,
                "a key of lang/en_US.yml that has no MessageKey constant");
    }

    @Test
    void everyConstantHasItsOwnKey() {
        final List<String> keys = MessageKey.all().stream().map(MessageKey::key).toList();

        assertThat(keys).doesNotHaveDuplicates();
    }

    @Test
    void englishTextsAreNotBlank() {
        assertThat(this.english).allSatisfy((key, text) -> assertThat(text)
                .as("the text of %s", key).isNotBlank());
    }

    @Test
    void keysAreDotSeparatedKebabCase() {
        assertThat(MessageKey.all()).extracting(MessageKey::key)
                .filteredOn(key -> !CLOUD_CAPTION_KEYS.contains(key))
                .allMatch(key -> key.matches("[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*)*"));
    }
}
