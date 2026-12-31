package net.serlith.sakurabans.core.message;

import net.serlith.sakurabans.core.configuration.ConfigFiles;
import org.geysermc.configurate.yaml.YamlConfigurationLoader;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

final class LangLoader {

    static final String DEFAULT_FILE = "en_US.yml";
    static final Locale BASE_LOCALE = Locale.US;

    private LangLoader() {
    }

    record Loaded(Map<Locale, Map<String, String>> texts, List<String> problems,
            List<String> notes) {
    }

    /** {@code optional}: the keys a file may hold though the built-in one doesn't. */
    static Loaded load(final Path dataDirectory, final Set<String> optional) {
        final List<String> problems = new ArrayList<>();
        final List<String> notes = new ArrayList<>();
        final Map<String, String> base = builtIn();
        final Map<Locale, Map<String, String>> texts = new LinkedHashMap<>();
        texts.put(BASE_LOCALE, new LinkedHashMap<>(base));
        final Path directory = dataDirectory.resolve("lang");
        try {
            Files.createDirectories(directory);
            final Path english = directory.resolve(DEFAULT_FILE);
            if (Files.notExists(english)) {
                try (InputStream input = resource()) {
                    Files.copy(input, english);
                }
            } else {
                complete(english, notes, problems);
            }
            try (Stream<Path> files = Files.list(directory)) {
                for (final Path file : files.filter(LangLoader::isLangFile).sorted().toList()) {
                    readFile(file, base, optional, texts, problems);
                }
            }
        } catch (final IOException e) {
            problems.add("lang: " + e.getMessage());
        }
        return new Loaded(texts, List.copyOf(problems), List.copyOf(notes));
    }

    static Map<String, String> builtIn() {
        try {
            return flatten(builtInTree());
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static CommentedConfigurationNode builtInTree() throws IOException {
        try (InputStream input = resource();
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(input, StandardCharsets.UTF_8))) {
            return ConfigFiles.builder().source(() -> reader).build().load();
        }
    }

    /**
     * Adds the messages an existing {@code en_US.yml} lacks, with the built-in text; a file
     * with every message, or one that can't be read, is never written.
     */
    private static void complete(final Path file, final List<String> notes,
            final List<String> problems) throws IOException {
        final YamlConfigurationLoader loader = ConfigFiles.builder().path(file).build();
        final CommentedConfigurationNode root;
        try {
            root = loader.load();
        } catch (final ConfigurateException e) {
            // Reported when the file is read.
            return;
        }
        final List<String> added = new ArrayList<>();
        merge(root, builtInTree(), "", added);
        if (added.isEmpty()) {
            return;
        }
        try {
            loader.save(root);
        } catch (final ConfigurateException e) {
            problems.add("lang/" + DEFAULT_FILE + " lacks messages and couldn't be saved with"
                    + " them: " + ConfigFiles.describe(e));
            return;
        }
        notes.add("Added to lang/" + DEFAULT_FILE + ": " + String.join(", ", added));
    }

    private static void merge(final CommentedConfigurationNode node,
            final CommentedConfigurationNode builtIn, final String path,
            final List<String> added) {
        if (!node.isMap() && !(node.parent() == null && node.empty())) {
            return;
        }
        builtIn.childrenMap().forEach((key, child) -> {
            final String childPath = path.isEmpty() ? String.valueOf(key) : path + "." + key;
            final CommentedConfigurationNode own = node.node(key);
            if (own.virtual()) {
                own.from(child);
                added.add(childPath);
            } else if (child.isMap()) {
                merge(own, child, childPath, added);
            }
        });
    }

    private static void readFile(final Path file, final Map<String, String> base,
            final Set<String> optional, final Map<Locale, Map<String, String>> texts,
            final List<String> problems) {
        final String name = file.getFileName().toString();
        final Locale locale = Locale.forLanguageTag(
                name.substring(0, name.length() - ".yml".length()).replace('_', '-'));
        final Map<String, String> read;
        try {
            read = flatten(ConfigFiles.builder().path(file).build().load());
        } catch (final ConfigurateException e) {
            problems.add("lang/" + name + ": " + ConfigFiles.describe(e)
                    + " (the file is ignored)");
            return;
        }
        final List<String> unknown = read.keySet().stream()
                .filter(key -> !base.containsKey(key) && !optional.contains(key))
                .sorted().toList();
        if (!unknown.isEmpty()) {
            problems.add("lang/" + name + ": unknown keys, ignored: " + String.join(", ", unknown));
        }
        if (locale.equals(BASE_LOCALE)) {
            final List<String> missing = base.keySet().stream()
                    .filter(key -> !read.containsKey(key)).sorted().toList();
            if (!missing.isEmpty()) {
                problems.add("lang/" + name + ": missing keys use the built-in English text: "
                        + String.join(", ", missing));
            }
        }
        final Map<String, String> target =
                texts.computeIfAbsent(locale, ignored -> new LinkedHashMap<>());
        read.forEach((key, text) -> {
            if (base.containsKey(key) || optional.contains(key)) {
                target.put(key, text);
            }
        });
    }

    private static Map<String, String> flatten(final ConfigurationNode root) {
        final Map<String, String> flat = new LinkedHashMap<>();
        flatten(root, "", flat);
        return flat;
    }

    private static void flatten(final ConfigurationNode node, final String path,
            final Map<String, String> flat) {
        if (node.isMap()) {
            node.childrenMap().forEach((key, child) -> flatten(child,
                    path.isEmpty() ? String.valueOf(key) : path + "." + key, flat));
        } else if (node.isList()) {
            // A list is a multi-line message (disconnect screens).
            flat.put(path, String.join("\n",
                    node.childrenList().stream().map(child -> child.getString("")).toList()));
        } else if (!node.isNull()) {
            flat.put(path, node.getString(""));
        }
    }

    private static boolean isLangFile(final Path file) {
        return Files.isRegularFile(file) && file.getFileName().toString().endsWith(".yml");
    }

    private static InputStream resource() {
        final InputStream input = LangLoader.class.getResourceAsStream("/lang/" + DEFAULT_FILE);
        if (input == null) {
            throw new UncheckedIOException(
                    new IOException("lang/en_US.yml is missing from the jar"));
        }
        return input;
    }
}
