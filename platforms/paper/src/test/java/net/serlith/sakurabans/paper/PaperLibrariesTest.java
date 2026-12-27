package net.serlith.sakurabans.paper;

import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** The generated library list Paper resolves at load. */
class PaperLibrariesTest {

    private static List<String> libraries() throws IOException {
        try (InputStream input = PaperLibrariesTest.class.getResourceAsStream(
                "/paper-libraries.txt")) {
            Assertions.assertThat(input).as("paper-libraries.txt").isNotNull();
            return new String(input.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .map(String::strip).filter(line -> !line.isEmpty()).toList();
        }
    }

    @Test
    void geoIpsReaderIsResolvedByPaper() throws IOException {
        // Eager, like the other libraries; only loaded where geoip.enabled is true.
        Assertions.assertThat(libraries())
                .anyMatch(line -> line.startsWith("com.maxmind.db:maxmind-db:"));
    }

    @Test
    void theShadedLibrariesAreNotListed() throws IOException {
        Assertions.assertThat(libraries()).noneMatch(line -> line.startsWith("com.google.guava:")
                || line.startsWith("com.google.code.gson:"));
    }
}
