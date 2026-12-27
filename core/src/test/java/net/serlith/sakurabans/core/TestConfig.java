package net.serlith.sakurabans.core;

import net.serlith.sakurabans.core.configuration.ConfigException;
import net.serlith.sakurabans.core.configuration.ConfigFiles;
import net.serlith.sakurabans.core.configuration.ConfigService;
import org.spongepowered.configurate.ConfigurationNode;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

/**
 * The configuration the tests run with. The values the tests rely on are written here, so the
 * shipped defaults can change without a test noticing; a test's own YAML wins over them.
 */
public final class TestConfig {

    /** The reason of a punishment issued without one. */
    public static final String DEFAULT_REASON = "No reason specified";
    /** How long a warning counts. */
    public static final Duration WARNING_EXPIRY = Duration.ofDays(30);
    /** How long staff aren't told again about the same refused player. */
    public static final Duration ATTEMPT_THROTTLE = Duration.ofSeconds(30);

    private static final String BASE =
            """
            reasons:
              default: No reason specified
            warnings:
              expire-after: 30d
            notifications:
              attempt-throttle: 30s
              public: [ban, mute, warn, kick]
            display:
              censor-ip-addresses: true
            enforcement:
              mute-command-blacklist: [me, say, tell, msg, w, whisper, r, reply, mail]
            alts:
              servers-without-ip-registration: [auth, limbo]
              join-notification:
                enabled: true
                only-if-punished: true
                threshold: 1
                limit: 20
            commands:
              labels:
                sakurabans: [sakurabans, sb]
                alts: [alts, dupeip]
                warns: [warns, warnings]
            """;

    private TestConfig() {
    }

    public static ConfigService load(final Path dir, final String yaml,
            final RecordingLogger log) {
        return load(dir, yaml, log, Map.of());
    }

    public static ConfigService load(final Path dir, final String yaml,
            final RecordingLogger log, final Map<String, String> environment) {
        try {
            write(dir, yaml);
            // The shipped console cooldown would refuse the tests' many punishments of one player
            // at one fixed instant; the tests of the cooldown write their own limits.yml.
            final Path limits = dir.resolve("limits.yml");
            if (Files.notExists(limits)) {
                Files.writeString(limits,
                        "reduce-to-limit: true\nconsole-cooldown: 0s\ngroups: {}\n");
            }
            final ConfigService config = new ConfigService(dir, log.logger(), environment);
            config.load();
            return config;
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        } catch (final ConfigException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Writes {@code config.yml}: the given keys, and the tests' values for the rest. */
    public static void write(final Path dir, final String yaml) {
        try {
            final ConfigurationNode root = ConfigFiles.builder().buildAndLoadString(yaml);
            fill(root, ConfigFiles.builder().buildAndLoadString(BASE));
            ConfigFiles.builder().path(dir.resolve("config.yml")).build().save(root);
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Adds what {@code target} lacks. A value it has stays, an empty list too. */
    private static void fill(final ConfigurationNode target, final ConfigurationNode base) {
        if (target.virtual()) {
            target.from(base);
        } else if (target.isMap() && base.isMap()) {
            base.childrenMap().forEach((key, child) -> fill(target.node(key), child));
        }
    }

}
