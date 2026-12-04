package net.serlith.sakurabans.core.command.module;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.serlith.sakurabans.core.command.CommandTest;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** /sb privacy. */
class PrivacyCommandsTest extends CommandTest {

    @Test
    void exportsAreWrittenAndErasesConfirmed() throws Exception {
        this.known(STEVE, "Steve");
        this.run(this.console, "sb privacy export Steve");
        Assertions.assertThat(this.console.last()).contains("Exported the data of Steve");
        final List<Path> files;
        try (Stream<Path> listing = Files.list(this.dir.resolve("exports"))) {
            files = listing.toList();
        }
        Assertions.assertThat(files).singleElement().satisfies(file -> {
            final JsonObject json = JsonParser.parseString(Files.readString(file))
                    .getAsJsonObject();
            Assertions.assertThat(json.get("uuid").getAsString()).isEqualTo(STEVE.toString());
            Assertions.assertThat(json.getAsJsonArray("names").get(0).getAsJsonObject()
                    .get("name").getAsString()).isEqualTo("Steve");
            Assertions.assertThat(json.get("profile").isJsonObject()).isTrue();
            Assertions.assertThat(json.getAsJsonArray("received")).isEmpty();
        });

        this.run(this.console, "sb privacy erase Steve");
        Assertions.assertThat(this.console.last()).contains("--confirm");
        Assertions.assertThat(this.players.profile(STEVE).join()).isPresent();
        this.run(this.console, "sb privacy erase Steve --confirm");
        Assertions.assertThat(this.console.last()).contains("Erased", "1 names removed",
                "addresses kept only as hashes");
        // The profile stays for its address links, without the name.
        Assertions.assertThat(this.players.profile(STEVE).join()).hasValueSatisfying(profile ->
                Assertions.assertThat(profile.name()).isEqualTo("erased"));

        // Exported again: the address as its hash, without plain text.
        Files.delete(files.getFirst());
        this.run(this.console, "sb privacy export " + STEVE);
        try (Stream<Path> listing = Files.list(this.dir.resolve("exports"))) {
            Assertions.assertThat(listing.toList()).singleElement().satisfies(file -> {
                final JsonObject address = JsonParser.parseString(Files.readString(file))
                        .getAsJsonObject().getAsJsonArray("addresses").get(0)
                        .getAsJsonObject();
                Assertions.assertThat(address.get("address").isJsonNull()).isTrue();
                Assertions.assertThat(address.get("hash").getAsString())
                        .isEqualTo(this.hasher.hex(this.home));
            });
        }
    }
}
