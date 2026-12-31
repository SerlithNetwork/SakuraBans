package net.serlith.sakurabans.core.command.module;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.serlith.sakurabans.api.validation.FieldError;
import net.serlith.sakurabans.core.admin.MessageField;
import net.serlith.sakurabans.core.admin.MessageSnapshot;
import net.serlith.sakurabans.core.admin.ValueOrigin;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.AdminResult;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** An optional message key in the editor's schema, snapshots and payload. */
class OptionalMessagesTest extends EditorTest {

    private static final MessageKey BASE = MessageKey.VICTIM_WARNED;
    private static final MessageKey VARIANT = MessageKey.optional("victim.warned-again", BASE);

    @Override
    protected List<MessageKey> messageKeys() {
        final List<MessageKey> keys = new ArrayList<>(MessageKey.all());
        keys.add(VARIANT);
        return keys;
    }

    private MessageField field(final MessageKey key) {
        return this.messageTemplates.schema().stream()
                .filter(field -> field.key().equals(key.key())).findFirst().orElseThrow();
    }

    private static MessageSnapshot ok(final AdminResult<MessageSnapshot> result) {
        Assertions.assertThat(result).isInstanceOf(AdminResult.Ok.class);
        return ((AdminResult.Ok<MessageSnapshot>) result).value();
    }

    private static JsonObject entry(final JsonElement array, final String name,
            final String value) {
        for (final JsonElement element : array.getAsJsonArray()) {
            if (element.getAsJsonObject().get(name).getAsString().equals(value)) {
                return element.getAsJsonObject();
            }
        }
        throw new AssertionError(value + " not in " + array);
    }

    @Test
    void theSchemaShowsWhatTheVariantReadsAs() {
        final MessageField base = this.field(BASE);
        final MessageField variant = this.field(VARIANT);

        Assertions.assertThat(variant.defaultText()).isEqualTo(base.defaultText()).isNotEmpty();
        Assertions.assertThat(variant.placeholders()).isEqualTo(base.placeholders())
                .isNotEmpty();
    }

    @Test
    void theSnapshotHasNoTextForTheVariantUntilAnOverrideSetsIt() {
        final MessageSnapshot unset = this.messageTemplates.messages(Locale.US);
        Assertions.assertThat(unset.texts()).doesNotContainKey(VARIANT.key())
                .containsKey(BASE.key());
        Assertions.assertThat(unset.origins()).containsEntry(VARIANT.key(), ValueOrigin.DEFAULT);

        final MessageSnapshot set = ok(this.messageTemplates.update(Locale.US,
                Map.of(VARIANT.key(), "Again: <reason>"), 0, CONSOLE).join());
        Assertions.assertThat(set.texts()).containsEntry(VARIANT.key(), "Again: <reason>");
        Assertions.assertThat(set.origins()).containsEntry(VARIANT.key(), ValueOrigin.OVERRIDE);
        Assertions.assertThat(this.messages.find(VARIANT, Locale.US)).contains("Again: <reason>");

        final MessageSnapshot reset = ok(this.messageTemplates.reset(Locale.US,
                Set.of(VARIANT.key()), set.version(), CONSOLE).join());
        Assertions.assertThat(reset.texts()).doesNotContainKey(VARIANT.key());
        Assertions.assertThat(this.messages.find(VARIANT, Locale.US))
                .isEqualTo(this.messages.find(BASE, Locale.US));
    }

    @Test
    void theVariantOfSomeLanguageFileIsItsFileText() throws IOException {
        Files.writeString(this.dir.resolve("lang/fr_FR.yml"),
                "victim:\n  warned-again: 'Encore: <reason>'\n");
        this.messages.load();

        final MessageSnapshot french = this.messageTemplates.messages(Locale.FRANCE);
        Assertions.assertThat(french.texts()).containsEntry(VARIANT.key(), "Encore: <reason>");
        Assertions.assertThat(french.origins()).containsEntry(VARIANT.key(), ValueOrigin.FILE);
        Assertions.assertThat(this.messageTemplates.fileText(VARIANT.key(), Locale.FRANCE))
                .contains("Encore: <reason>");
        Assertions.assertThat(this.messageTemplates.fileText(VARIANT.key(), Locale.US))
                .isEmpty();
    }

    @Test
    void keysThatAreNoVariantAreStillRefused() {
        Assertions.assertThat(this.messageTemplates.validate(
                Map.of(VARIANT.key(), "Again", "victim.warned-never", "Never"), Set.of()))
                .extracting(FieldError::path).containsExactly("victim.warned-never");
    }

    @Test
    void thePayloadListsTheVariantAndSendsNoFileTextWhileNoFileHasOne() throws IOException {
        Files.writeString(this.dir.resolve("lang/fr_FR.yml"),
                "victim:\n  warned-again: 'Encore: <reason>'\n");
        this.messages.load();

        final JsonObject messages = this.open(this.console, "").payload()
                .getAsJsonObject("messages");

        final JsonObject field = entry(messages.get("fields"), "key", VARIANT.key());
        Assertions.assertThat(field.get("default").getAsString())
                .isEqualTo(this.field(BASE).defaultText());
        final JsonObject english = entry(messages.get("locales"), "locale", "en_US")
                .getAsJsonObject("fileTexts");
        Assertions.assertThat(english.has(VARIANT.key())).isFalse();
        Assertions.assertThat(english.has(BASE.key())).isTrue();
        Assertions.assertThat(entry(messages.get("locales"), "locale", "fr_FR")
                .getAsJsonObject("fileTexts").get(VARIANT.key()).getAsString())
                .isEqualTo("Encore: <reason>");
    }
}
