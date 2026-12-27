package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.core.RecordingLogger;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * What the environment sets is listed by name, and its secrets are in no payload, registry
 * row, meta value or log line.
 */
class EnvironmentCommandsTest extends EditorTest {

    private static final String PASSWORD = "pw-secret-from-the-environment";

    @Override
    protected String configYaml() {
        // The token isn't in the file: the environment gives it.
        return "web:\n  url: '" + this.site.url() + "/'\n";
    }

    @Override
    protected Map<String, String> environment() {
        return Map.of(
                "SAKURABANS_WEB_TOKEN", TOKEN,
                "SAKURABANS_SERVER_CATEGORIES", "survival",
                "SAKURABANS_STORAGE_PASSWORD", PASSWORD);
    }

    private List<String> lines(final String command) {
        this.console.clear();
        this.run(this.console, command);
        return this.console.texts();
    }

    private String fromEnvironment(final String source, final String key, final String value) {
        return this.rendered(MessageKey.SETTINGS_EFFECTIVE_ENVIRONMENT_ENTRY, "source", source,
                "key", key, "value", value);
    }

    @Test
    void effectiveListsTheEnvironmentByNameWithoutSecrets() {
        final List<String> lines = this.lines("sb settings list --effective");

        final String hidden = this.rendered(MessageKey.SETTINGS_SECRET_SET);
        Assertions.assertThat(lines).contains(
                this.rendered(MessageKey.SETTINGS_EFFECTIVE_ENVIRONMENT_HEADER, "count", 3),
                this.fromEnvironment("SAKURABANS_SERVER_CATEGORIES", "server.categories",
                        "[survival]"),
                this.fromEnvironment("SAKURABANS_STORAGE_PASSWORD", "storage.password", hidden),
                this.fromEnvironment("SAKURABANS_WEB_TOKEN", "web.token", hidden));
        Assertions.assertThat(String.join("\n", lines)).doesNotContain(PASSWORD, TOKEN);
        // The environment decided the server's categories, so the scopes follow.
        Assertions.assertThat(this.config.settings().server().categories())
                .containsExactly("survival");
        Assertions.assertThat(lines.getFirst()).matches(this.saying(
                MessageKey.SETTINGS_EFFECTIVE_HEADER)).contains("category:survival");
    }

    @Test
    void theEnvironmentsSecretsAreInNoPayloadRegistryRowMetaValueOrLog() throws Exception {
        this.known(STEVE, "Steve");
        this.registry.refresh().join();

        Assertions.assertThat(this.open(this.console, "").payload().toString())
                .doesNotContain(PASSWORD, TOKEN);
        Assertions.assertThat(this.registry.self().fileValues())
                .doesNotContain(PASSWORD, TOKEN);
        Assertions.assertThat(this.registry.self().toString())
                .doesNotContain(PASSWORD, TOKEN);
        final List<String> meta = this.read(dsl -> dsl.select(SakuraTables.META.V)
                .from(SakuraTables.META).fetch(SakuraTables.META.V));
        Assertions.assertThat(meta).noneMatch(value -> value.contains(PASSWORD));
        Assertions.assertThat(Stream.of("trace", "debug", "info", "warn", "error")
                .flatMap(level -> this.log.entries(level).stream())
                .map(RecordingLogger.Entry::format))
                .noneMatch(line -> line.contains(PASSWORD) || line.contains(TOKEN))
                .anyMatch(line -> line.contains("SAKURABANS_STORAGE_PASSWORD"));
        Assertions.assertThat(this.config.storage().toString()).doesNotContain(PASSWORD);
        Assertions.assertThat(this.config.settings().toString()).doesNotContain(TOKEN);

        Assertions.assertThat(Files.readString(this.dir.resolve("storage.yml")))
                .doesNotContain(PASSWORD);
    }
}
