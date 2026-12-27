package net.serlith.sakurabans.core.configuration;

import io.leangen.geantyref.GenericTypeReflector;
import net.serlith.sakurabans.api.model.GlobalScope;
import net.serlith.sakurabans.core.RecordingLogger;
import net.serlith.sakurabans.core.configuration.file.*;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.FieldData;
import org.spongepowered.configurate.objectmapping.ObjectMapper;

import java.io.InputStream;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** The files generated from their models (D50). */
class GeneratedFilesTest {

    private static final Map<String, Class<?>> MODELS = models();

    /** Leaf keys without a comment: their name says it all, or their section's comment does. */
    private static final Set<String> SELF_EXPLAINING = selfExplaining();

    @TempDir
    private Path dir;

    private final RecordingLogger log = new RecordingLogger();

    private static Map<String, Class<?>> models() {
        final Map<String, Class<?>> models = new LinkedHashMap<>();
        models.put(ConfigFiles.CONFIG, MainConfig.class);
        models.put(ConfigFiles.STORAGE, StorageConfig.class);
        models.put(ConfigFiles.LIMITS, LimitsConfig.class);
        models.put(ConfigFiles.WEBHOOKS, WebhooksConfig.class);
        models.put(ConfigFiles.IMPORT, ImportConfig.class);
        return Collections.unmodifiableMap(models);
    }

    private static Set<String> selfExplaining() {
        final Set<String> keys = new HashSet<>();
        for (final String type : List.of("ban", "mute", "warn", "kick")) {
            keys.add("config.yml:reasons.require." + type);
        }
        keys.add("config.yml:geoip.license-key");
        keys.add("storage.yml:username");
        keys.add("storage.yml:password");
        for (final String source : List.of("self", "libertybans", "litebans", "advancedban",
                "banmanager")) {
            for (final String key : List.of("jdbc-url", "username", "password", "table-prefix")) {
                keys.add("import.yml:" + source + "." + key);
            }
        }
        keys.add("import.yml:vanilla.banned-players");
        keys.add("import.yml:vanilla.banned-ips");
        return Set.copyOf(keys);
    }

    private ConfigService service(final Map<String, String> environment) {
        return new ConfigService(this.dir, this.log.logger(), environment);
    }

    /** Loads every generated file, import.yml too. */
    private void start(final Map<String, String> environment) throws Exception {
        final ConfigService service = this.service(environment);
        service.load();
        service.imports();
    }

    private String read(final String name) throws Exception {
        return Files.readString(this.dir.resolve(name));
    }

    private void write(final String name, final String yaml) throws Exception {
        Files.createDirectories(this.dir);
        Files.writeString(this.dir.resolve(name), yaml);
    }

    /** Whether every line of {@code original} is in {@code file}, in the same order. */
    static boolean inOrder(final String file, final String original) {
        final Iterator<String> lines = file.lines().iterator();
        for (final String wanted : original.lines().toList()) {
            boolean found = false;
            while (lines.hasNext()) {
                if (lines.next().equals(wanted)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }

    private List<String> added() {
        return this.log.entries("info").stream().map(RecordingLogger.Entry::format)
                .filter(line -> line.startsWith("Added to ")).toList();
    }

    @Test
    void missingFilesAreWrittenCompleteWithTheirHeader() throws Exception {
        this.start(Map.of());

        Assertions.assertThat(this.log.entries("warn")).as("no unknown or missing keys").isEmpty();
        Assertions.assertThat(this.added()).isEmpty();
        for (final Map.Entry<String, Class<?>> model : MODELS.entrySet()) {
            final String text = this.read(model.getKey());
            Assertions.assertThat(text).as(model.getKey()).startsWith("# SakuraBans ")
                    .contains("# Documentation: https://sakura.serlith.net/docs/configuration/");
            final CommentedConfigurationNode loaded =
                    ConfigFiles.loader(this.dir.resolve(model.getKey())).load();
            Assertions.assertThat(ModelFiles.missing(loaded, model.getValue())).isEmpty();
        }
    }

    @Test
    void everyLeafKeyHasCommentsOrExplainsItself() throws Exception {
        this.start(Map.of());

        final List<String> uncommented = new ArrayList<>();
        final Set<String> leaves = new HashSet<>();
        for (final Map.Entry<String, Class<?>> model : MODELS.entrySet()) {
            final CommentedConfigurationNode root =
                    ConfigFiles.loader(this.dir.resolve(model.getKey())).load();
            leaves(model.getKey(), root, model.getValue(), "", leaves, uncommented);
        }

        Assertions.assertThat(uncommented).as("leaf keys without a comment")
                .containsExactlyInAnyOrderElementsOf(SELF_EXPLAINING);
        Assertions.assertThat(leaves).containsAll(SELF_EXPLAINING);
    }

    private static void leaves(final String file, final ConfigurationNode node, final Type model,
            final String path, final Set<String> leaves, final List<String> uncommented)
            throws Exception {
        for (final FieldData<?, ?> field : ObjectMapper.factory().get(model).fields()) {
            final ConfigurationNode child = field.resolveNode(node);
            Assertions.assertThat(child).isNotNull();
            final String key = path + child.key();
            final Type type = field.resolvedType().getType();
            if (GenericTypeReflector.erase(type).isAnnotationPresent(ConfigSerializable.class)) {
                leaves(file, child, type, key + ".", leaves, uncommented);
                continue;
            }
            leaves.add(file + ":" + key);
            final String comment = ((CommentedConfigurationNode) child).comment();
            if (comment == null || comment.chars().allMatch(c -> c == 0 || c == '\n')) {
                uncommented.add(file + ":" + key);
            }
        }
    }

    @Test
    void completeFilesAreNeverWritten() throws Exception {
        this.start(Map.of());
        final Map<String, String> generated = new HashMap<>();
        for (final String name : MODELS.keySet()) {
            generated.put(name, this.read(name));
        }
        // A user's edits, all keys still there: values, formatting, a comment of their own.
        final String config = generated.get(ConfigFiles.CONFIG)
                .replace("  name: ''", "  name:   \"lobby\"    # this server")
                .replace("  categories: []", "  categories:\n    - survival\n\n    - pvp");
        this.write(ConfigFiles.CONFIG, config);

        this.start(Map.of());
        this.start(Map.of("SAKURABANS_STORAGE_PASSWORD", "hunter2"));

        Assertions.assertThat(this.dir.resolve(ConfigFiles.CONFIG)).hasContent(config);
        for (final String name : MODELS.keySet()) {
            if (!name.equals(ConfigFiles.CONFIG)) {
                Assertions.assertThat(this.read(name)).as(name).isEqualTo(generated.get(name));
            }
        }
        Assertions.assertThat(this.added()).isEmpty();
    }

    @Test
    void dryRunsOfOverridesWriteNoFile() throws Exception {
        final ConfigService service = this.service(Map.of());
        service.load();
        // Since the load, one file lost a key and another was deleted.
        final String partial = "reduce-to-limit: true\ngroups: {}\n";
        this.write(ConfigFiles.LIMITS, partial);
        Files.delete(this.dir.resolve(ConfigFiles.WEBHOOKS));

        Assertions.assertThat(service.checkOverrides(Map.of())).isEmpty();
        Assertions.assertThat(service.checkOverrides(Map.of(GlobalScope.INSTANCE,
                Map.of("notifications.attempt-throttle", "soon"))))
                .extracting(ConfigIssue::path).containsExactly("notifications.attempt-throttle");

        Assertions.assertThat(this.read(ConfigFiles.LIMITS)).isEqualTo(partial);
        Assertions.assertThat(this.dir.resolve(ConfigFiles.WEBHOOKS)).doesNotExist();
        Assertions.assertThat(this.added()).isEmpty();

        // A reload is what completes them.
        Assertions.assertThat(service.reload()).isInstanceOf(ReloadResult.Reloaded.class);
        Assertions.assertThat(this.added()).hasSize(1);
        Assertions.assertThat(this.dir.resolve(ConfigFiles.WEBHOOKS)).exists();
    }

    @Test
    void userCommentsStayWhenKeysAreAdded() throws Exception {
        final String storage =
                """
                # My own header
                # over two lines

                # The database we use.
                type: H2

                # Our pool.
                pool:
                  maximum-size: 12


                  minimum-idle: 3
                properties:
                  # the driver's
                  useSSL: "false"
                table-prefix: 'sb_'
                """;
        this.write(ConfigFiles.STORAGE, storage);

        this.start(Map.of());

        final String saved = this.read(ConfigFiles.STORAGE);
        Assertions.assertThat(inOrder(saved, storage)).as(saved).isTrue();
        Assertions.assertThat(saved).startsWith("# My own header\n# over two lines\n\n")
                .doesNotContain("SakuraBans storage")
                // The user's blank lines stay; a key without a comment gets the model's.
                .contains("  # The most connections open at once.\n  maximum-size: 12\n\n\n"
                        + "  # Connections kept open while idle, from 0 up to maximum-size.\n"
                        + "  minimum-idle: 3\n")
                // Added, with its comment.
                .contains("  # How long a connection is kept before it is replaced.\n"
                        + "  # - Keep it shorter than the database's own connection time limit.\n"
                        + "  max-lifetime: 30m\n")
                .contains("database: sakurabans");
        // The user's comment stays and isn't joined by the model's.
        Assertions.assertThat(saved).doesNotContain("# The database:");
        Assertions.assertThat(this.added()).containsExactly("Added to storage.yml: h2, host, port,"
                + " database, username, password, schema, pool.connection-timeout,"
                + " pool.max-lifetime, sync");

        // Complete now: the next start leaves it alone.
        this.start(Map.of());
        Assertions.assertThat(this.dir.resolve(ConfigFiles.STORAGE)).hasContent(saved);
    }

    @Test
    void secretsFromTheEnvironmentNeverReachTheFiles() throws Exception {
        this.write(ConfigFiles.STORAGE, "type: H2\n");
        this.write(ConfigFiles.CONFIG, "server:\n  name: lobby\n");
        final Map<String, String> environment = Map.of(
                "SAKURABANS_STORAGE_PASSWORD", "env-secret-password",
                "SAKURABANS_STORAGE_USERNAME", "env-user",
                "SAKURABANS_WEB_TOKEN", "env-secret-token",
                "SAKURABANS_CONFIG", "{\"storage.properties\": {\"sslKey\": \"env-json-secret\"}}");

        final ConfigService service = this.service(environment);
        service.load();

        Assertions.assertThat(service.storage().password()).isEqualTo("env-secret-password");
        Assertions.assertThat(this.added()).hasSize(2);
        try (var files = Files.list(this.dir)) {
            for (final Path file : files.filter(Files::isRegularFile).toList()) {
                Assertions.assertThat(Files.readString(file)).as(file.getFileName().toString())
                        .doesNotContain("env-secret-password", "env-user", "env-secret-token",
                                "env-json-secret");
            }
        }
        Assertions.assertThat(this.read(ConfigFiles.STORAGE)).contains("password: ''",
                "username: sakurabans");
    }

    @Test
    void entriesOfUserDefinedMapsAreNeverPutBack() throws Exception {
        final String webhooks =
                """
                enabled: false
                routes:
                  ban:
                    title: Banned
                """;
        final String config =
                """
                commands:
                  labels:
                    warns: [warns]
                scopes:
                  categories:
                    minigames: [bedwars-1]
                warnings:
                  actions:
                    '3': ['kick {victim}']
                """;
        final String limits =
                """
                groups:
                  helper:
                    permission: sakurabans.group.helper
                """;
        this.write(ConfigFiles.WEBHOOKS, webhooks);
        this.write(ConfigFiles.CONFIG, config);
        this.write(ConfigFiles.LIMITS, limits);

        final ConfigService service = this.service(Map.of());
        service.load();

        final CommentedConfigurationNode savedWebhooks =
                ConfigFiles.loader(this.dir.resolve(ConfigFiles.WEBHOOKS)).load();
        Assertions.assertThat(savedWebhooks.node("routes").childrenMap()).containsOnlyKeys("ban");
        Assertions.assertThat(savedWebhooks.node("routes", "ban").childrenMap())
                .containsOnlyKeys("title");
        Assertions.assertThat(savedWebhooks.node("username").virtual())
                .as("a key the file lacks is still added").isFalse();
        final CommentedConfigurationNode savedConfig =
                ConfigFiles.loader(this.dir.resolve(ConfigFiles.CONFIG)).load();
        Assertions.assertThat(savedConfig.node("commands", "labels").childrenMap())
                .containsOnlyKeys("warns");
        Assertions.assertThat(savedConfig.node("scopes", "categories").childrenMap())
                .containsOnlyKeys("minigames");
        Assertions.assertThat(savedConfig.node("warnings", "actions").childrenMap())
                .containsOnlyKeys("3");
        Assertions.assertThat(savedConfig.node("lockdown", "persist").virtual()).isFalse();
        final CommentedConfigurationNode savedLimits =
                ConfigFiles.loader(this.dir.resolve(ConfigFiles.LIMITS)).load();
        Assertions.assertThat(savedLimits.node("groups", "helper").childrenMap())
                .containsOnlyKeys("permission");
        Assertions.assertThat(service.webhooks().routes()).containsOnlyKeys("ban");
        Assertions.assertThat(service.settings().commands().labels()).containsOnlyKeys("warns");

        // A map left out as a whole is a missing key: it gets its defaults.
        this.write(ConfigFiles.WEBHOOKS, "enabled: false\n");
        this.service(Map.of()).load();
        Assertions.assertThat(ConfigFiles.loader(this.dir.resolve(ConfigFiles.WEBHOOKS)).load()
                .node("routes").childrenMap().keySet()).hasSize(new WebhooksConfig().routes().size());
    }

    @Test
    void filesWithErrorsAreNeverWritten() throws Exception {
        final String config = "enforcement:\n  address-strictness: NOPE\n";
        final String limits = "console-cooldown: [1s]\n";
        final String broken = "server: [unclosed\n";
        this.write(ConfigFiles.CONFIG, config);
        this.write(ConfigFiles.LIMITS, limits);
        this.write(ConfigFiles.WEBHOOKS, broken);

        Assertions.assertThat(this.service(Map.of()).reload()).isInstanceOf(ReloadResult.Failed.class);
        Assertions.assertThatThrownBy(this.service(Map.of())::load)
                .isInstanceOf(ConfigException.class);

        Assertions.assertThat(this.dir.resolve(ConfigFiles.CONFIG)).hasContent(config);
        Assertions.assertThat(this.dir.resolve(ConfigFiles.LIMITS)).hasContent(limits);
        Assertions.assertThat(this.dir.resolve(ConfigFiles.WEBHOOKS)).hasContent(broken);
        Assertions.assertThat(this.added()).isEmpty();
    }

    @Test
    void theShippedTemplatesAndMessagesHaveNoComments() throws Exception {
        for (final String resource : List.of("/defaults/templates.yml", "/lang/en_US.yml")) {
            try (InputStream input = GeneratedFilesTest.class.getResourceAsStream(resource)) {
                Assertions.assertThat(input).as(resource).isNotNull();
                final String text = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                Assertions.assertThat(text.lines()).as(resource)
                        .noneMatch(line -> line.stripLeading().startsWith("#"));
            }
        }
    }
}
