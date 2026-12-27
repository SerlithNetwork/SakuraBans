package net.serlith.sakurabans.core.configuration;

import net.serlith.sakurabans.core.configuration.serializer.DurationSerializer;
import org.geysermc.configurate.yaml.BlankLineStyle;
import org.geysermc.configurate.yaml.NodeStyle;
import org.geysermc.configurate.yaml.YamlConfigurationLoader;
import org.jspecify.annotations.Nullable;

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

    /** Keeps the blank lines a file has, and never folds a long value over two lines. */
    public static YamlConfigurationLoader.Builder builder() {
        return YamlConfigurationLoader.builder()
                .nodeStyle(NodeStyle.BLOCK)
                .indent(2)
                .blankLineStyle(BlankLineStyle.KEEP)
                .lineLength(Integer.MAX_VALUE)
                .defaultOptions(options -> options.serializers(builder ->
                        builder.register(Duration.class, new DurationSerializer())));
    }

    /** The comment at the top of a file generated from its model. */
    static @Nullable String header(final String name) {
        return switch (name) {
            case CONFIG -> "SakuraBans main configuration.\n"
                    + "Durations look like 30s, 10m, 1h30m, 7d, 2w, 1mo (30 days) or 1y (365 days).\n"
                    + "Documentation: https://sakura.serlith.net/docs/configuration/config";
            case STORAGE -> "SakuraBans storage: the database, its connection pool and sync. Changes need a restart.\n"
                    + "Every key can also be set from the environment, for example SAKURABANS_STORAGE_PASSWORD.\n"
                    + "Documentation: https://sakura.serlith.net/docs/configuration/storage";
            case LIMITS -> "SakuraBans limits: how long and how often staff may punish, and whether they need templates.\n"
                    + "Documentation: https://sakura.serlith.net/docs/configuration/limits";
            case WEBHOOKS -> "SakuraBans Discord webhooks. Only the server where something happens posts it.\n"
                    + "Documentation: https://sakura.serlith.net/docs/configuration/webhooks";
            case IMPORT -> "SakuraBans imports: where /sb import <source> reads other plugins' data.\n"
                    + "Edits need no reload. Stop the other plugin first. Relative paths start at the server folder.\n"
                    + "Documentation: https://sakura.serlith.net/docs/configuration/import";
            default -> null;
        };
    }

    /** Copies a file shipped as it is (templates.yml) when it is missing. */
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
