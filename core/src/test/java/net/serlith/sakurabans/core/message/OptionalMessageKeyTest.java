package net.serlith.sakurabans.core.message;

import net.serlith.sakurabans.api.model.GlobalScope;
import net.serlith.sakurabans.api.model.Scope;
import net.serlith.sakurabans.api.model.ServerScope;
import net.serlith.sakurabans.core.RecordingLogger;
import net.serlith.sakurabans.core.configuration.ConfigService;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** A key no file ships: read as its fallback until a file or an override defines it. */
class OptionalMessageKeyTest {

    private static final MessageKey BASE = MessageKey.ERROR_NOT_READY;
    private static final MessageKey VARIANT = MessageKey.optional("error.not-ready-later", BASE);
    private static final MessageKey NESTED =
            MessageKey.optional("error.not-ready-much-later", VARIANT);
    private static final String ENGLISH_BASE = "error:\n  not-ready: 'Base <player_bans>'\n";
    private static final String FRENCH_BASE = "error:\n  not-ready: 'Socle'\n";

    @TempDir
    private Path dir;

    private final RecordingLogger log = new RecordingLogger();
    private MessageService messages;

    @BeforeEach
    void prepare() throws Exception {
        Files.writeString(this.dir.resolve("config.yml"), "server:\n  name: lobby\n");
        Files.createDirectories(this.dir.resolve("lang"));
        final ConfigService config = new ConfigService(this.dir, this.log.logger());
        config.load();
        this.messages = new MessageService(this.dir, config, this.log.logger(),
                new NetworkTotals(), List.of(BASE, VARIANT, NESTED));
    }

    private List<String> load(final String english, final String french) throws IOException {
        Files.writeString(this.dir.resolve("lang/en_US.yml"), english);
        Files.writeString(this.dir.resolve("lang/fr_FR.yml"), french);
        return this.messages.load();
    }

    private String text(final MessageKey key, final Locale locale) {
        return this.messages.find(key, locale).orElseThrow();
    }

    private void override(final Scope scope, final Locale locale, final String text) {
        this.messages.overrides(Map.of(scope, Map.of(locale, Map.of(VARIANT.key(), text))));
    }

    @Test
    void theVariantNothingDefinesReadsAsItsBaseInTheViewersLocale() throws IOException {
        this.load(ENGLISH_BASE, FRENCH_BASE);

        Assertions.assertThat(this.text(VARIANT, Locale.US)).isEqualTo("Base <player_bans>");
        Assertions.assertThat(this.text(VARIANT, Locale.FRANCE)).isEqualTo("Socle");
        Assertions.assertThat(this.text(NESTED, Locale.FRANCE)).isEqualTo("Socle");
        Assertions.assertThat(this.messages.find(VARIANT.key(), Locale.US)).isEmpty();
        Assertions.assertThat(this.messages.renderPlain(VARIANT, Locale.FRANCE))
                .isEqualTo(this.messages.renderPlain(BASE, Locale.FRANCE));
    }

    @Test
    void theLanguageFileDefinesTheVariantForItsLocale() throws IOException {
        this.load(ENGLISH_BASE, FRENCH_BASE + "  not-ready-later: 'Variante'\n");

        Assertions.assertThat(this.text(VARIANT, Locale.FRANCE)).isEqualTo("Variante");
        Assertions.assertThat(this.text(VARIANT, Locale.CANADA_FRENCH)).isEqualTo("Variante");
        Assertions.assertThat(this.text(NESTED, Locale.FRANCE)).isEqualTo("Variante");
        Assertions.assertThat(this.text(BASE, Locale.FRANCE)).isEqualTo("Socle");
        // English is neither the file's locale nor behind it in the order.
        Assertions.assertThat(this.text(VARIANT, Locale.US)).isEqualTo("Base <player_bans>");
    }

    @Test
    void theVariantOfTheDefaultLocaleWinsOverTheBaseInTheViewersLocale() throws IOException {
        this.load(ENGLISH_BASE + "  not-ready-later: 'Variant'\n", FRENCH_BASE);

        Assertions.assertThat(this.text(VARIANT, Locale.FRANCE)).isEqualTo("Variant");
        Assertions.assertThat(this.text(BASE, Locale.FRANCE)).isEqualTo("Socle");
    }

    @Test
    void anOverrideDefinesTheVariantWhereItsScopeApplies() throws IOException {
        this.load(ENGLISH_BASE, FRENCH_BASE);

        this.override(GlobalScope.INSTANCE, Locale.US, "Network");
        Assertions.assertThat(this.text(VARIANT, Locale.US)).isEqualTo("Network");
        Assertions.assertThat(this.text(BASE, Locale.US)).isEqualTo("Base <player_bans>");

        this.override(ServerScope.of("lobby"), Locale.US, "Lobby");
        Assertions.assertThat(this.text(VARIANT, Locale.US)).isEqualTo("Lobby");

        this.override(ServerScope.of("skywars"), Locale.US, "Skywars");
        Assertions.assertThat(this.text(VARIANT, Locale.US)).isEqualTo("Base <player_bans>");
    }

    @Test
    void theTagsOfTheBaseCountWhileItIsWhatTheVariantReadsAs() throws IOException {
        this.load(ENGLISH_BASE, FRENCH_BASE);
        final List<String> tags = List.of("player_bans");

        Assertions.assertThat(this.messages.uses(VARIANT, tags)).isTrue();
        Assertions.assertThat(this.messages.uses(VARIANT, List.of("player_mutes"))).isFalse();
    }

    @Test
    void theLoaderKeepsAnOptionalKeyAndNeverAsksForIt() throws IOException {
        final Path english = this.dir.resolve("lang/en_US.yml");
        final List<String> defined =
                this.load(ENGLISH_BASE, FRENCH_BASE + "  not-ready-later: 'Variante'\n");

        Assertions.assertThat(defined).noneMatch(problem -> problem.contains(VARIANT.key()));
        Assertions.assertThat(this.messages.fileText(VARIANT.key(), Locale.FRANCE))
                .contains("Variante");
        // The English file was completed with what is shipped, and with nothing else.
        Assertions.assertThat(Files.readString(english))
                .contains("database-timeout").doesNotContain("not-ready-later");
        Assertions.assertThat(this.messages.fileText(VARIANT.key(), Locale.US)).isEmpty();
        Assertions.assertThat(this.messages.load())
                .noneMatch(problem -> problem.contains(VARIANT.key()));
    }

    @Test
    void keysThatAreNotOptionalAreStillUnknownToTheLoader() throws IOException {
        this.load(ENGLISH_BASE, FRENCH_BASE + "  not-ready-later: 'Variante'\n");

        final LangLoader.Loaded loaded = LangLoader.load(this.dir, Set.of());

        Assertions.assertThat(loaded.problems())
                .anyMatch(problem -> problem.contains(VARIANT.key()));
        Assertions.assertThat(loaded.texts().get(Locale.FRANCE))
                .doesNotContainKey(VARIANT.key());
    }
}
