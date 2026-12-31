package net.serlith.sakurabans.core.configuration;

import net.serlith.sakurabans.core.RecordingLogger;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** {@code players.max-name-length}: from Minecraft's 16 to the 32 the database holds. */
class PlayerNameLengthSettingTest {

    @TempDir
    private Path dir;

    private final RecordingLogger log = new RecordingLogger();

    private ConfigService load(final String yaml) throws Exception {
        Files.writeString(this.dir.resolve(ConfigFiles.CONFIG), yaml);
        final ConfigService service = new ConfigService(this.dir, this.log.logger(), Map.of());
        service.load();
        return service;
    }

    @Test
    void theLengthIsSixteenUnlessSet() throws Exception {
        Assertions.assertThat(this.load("").settings().players().maxNameLength()).isEqualTo(16);
        Assertions.assertThat(this.load("players:\n  max-name-length: 32\n").settings()
                .players().maxNameLength()).isEqualTo(32);
    }

    @Test
    void lengthsOutsideTheRangeAreErrors() {
        for (final int length : new int[] {15, 33}) {
            Assertions.assertThatThrownBy(
                            () -> this.load("players:\n  max-name-length: " + length + "\n"))
                    .isInstanceOfSatisfying(ConfigException.class, e -> Assertions
                            .assertThat(e.errors()).extracting(ConfigIssue::path)
                            .containsExactly("players.max-name-length"));
        }
    }

    @Test
    void listsOfPlayersTakeNamesOfThatLength() throws Exception {
        final String name = "x".repeat(20);

        Assertions.assertThat(this.load("players:\n  max-name-length: 20\nalts:\n"
                        + "  hidden-players: [" + name + "]\n").settings().alts()
                .hiddenPlayers().names()).containsExactly(name);
    }
}
