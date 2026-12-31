package net.serlith.sakurabans.core.message;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class MessageKeyTest {

    private final Map<String, String> english = LangLoader.builtIn();

    @Test
    void everyShippedKeyExistsInEnglish() {
        assertThat(this.english.keySet()).containsAll(MessageKey.all().stream()
                .filter(key -> !key.optional()).map(MessageKey::key).toList());
    }

    @Test
    void noOptionalKeyIsShipped() {
        assertThat(MessageKey.all().stream().filter(MessageKey::optional).map(MessageKey::key))
                .noneMatch(this.english::containsKey);
    }

    @Test
    void everyOptionalKeyEndsAtOneThatIsShipped() {
        assertThat(MessageKey.all()).allSatisfy(key -> assertThat(this.english)
                .as("what %s reads as", key.key()).containsKey(key.shipped().key()));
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
                .allMatch(key -> key.matches("[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*)*"));
    }
}
