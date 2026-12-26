package net.serlith.sakurabans.core.configuration;

import net.serlith.sakurabans.core.configuration.serializer.DurationSerializer;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

public final class ConfigFiles {

    static final String CONFIG = "config.yml";
    static final String STORAGE = "storage.yml";
    static final String LIMITS = "limits.yml";
    static final String WEBHOOKS = "webhooks.yml";
    static final String IMPORT = "import.yml";

    private ConfigFiles() {
    }

    static YamlConfigurationLoader loader(final Path file) {
        return builder().path(file).build();
    }

    static YamlConfigurationLoader.Builder builder() {
        return YamlConfigurationLoader.builder()
                .nodeStyle(NodeStyle.BLOCK)
                .indent(2)
                .defaultOptions(options -> options.serializers(builder ->
                        builder.register(Duration.class, new DurationSerializer())));
    }

    static Path ensureDefault(final Path directory, final String name) throws IOException {
        final Path file = directory.resolve(name);
        if (Files.notExists(file)) {
            Files.createDirectories(directory);
            try (InputStream input = defaultResource(name)) {
                Files.copy(input, file);
            }
        }
        return file;
    }

    /**
     * An exception's message, followed by its cause's: a YAML syntax error has its line and
     * column only in the parser's exception, which the loader wraps.
     */
    public static String describe(final Exception e) {
        final String message = e.getMessage();
        final String own = message == null ? e.getClass().getSimpleName() : flat(message);
        final Throwable cause = e.getCause();
        final String parser = cause == null || cause.getMessage() == null ? ""
                : flat(cause.getMessage());
        return parser.isEmpty() || own.contains(parser) ? own : own + ": " + parser;
    }

    /** On one line: the parser's message spans several, with a snippet of the file. */
    private static String flat(final String text) {
        return text.strip().replaceAll("\\s+", " ");
    }

    static InputStream defaultResource(final String name) {
        final InputStream input = ConfigFiles.class.getResourceAsStream("/defaults/" + name);
        if (input == null) {
            throw new UncheckedIOException(
                    new IOException("the default " + name + " is missing from the jar"));
        }
        return input;
    }
}
