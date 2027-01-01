package net.serlith.sakurabans.core.notify;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.serlith.sakurabans.core.configuration.settings.WebhookSettings;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** A route's text above the embed and its thumbnail. */
class WebhookPayloadTest {

    private static final WebhookSettings SETTINGS = new WebhookSettings(true, null, "Blossom",
            null, false, Map.of());

    private static JsonObject payload(final String content, final String thumbnail,
            final Map<String, String> values) {
        final WebhookSettings.Route route = new WebhookSettings.Route(true, null, content,
                "Ban", 0xff0000, "{victim} was banned", thumbnail, List.of());
        return JsonParser.parseString(WebhookService.payload(SETTINGS, route, values,
                Instant.EPOCH)).getAsJsonObject();
    }

    private static JsonObject embed(final JsonObject payload) {
        return payload.getAsJsonArray("embeds").get(0).getAsJsonObject();
    }

    @Test
    void contentAndThumbnailsTakePlaceholders() {
        final JsonObject payload = payload("{victim} is out", "https://heads.example/{uuid}.png",
                Map.of("victim", "Steve", "uuid", "0f6b8d6a"));

        Assertions.assertThat(payload.get("content").getAsString()).isEqualTo("Steve is out");
        Assertions.assertThat(embed(payload).getAsJsonObject("thumbnail").get("url")
                .getAsString()).isEqualTo("https://heads.example/0f6b8d6a.png");
    }

    @Test
    void routesWithoutThemPostTheEmbedAlone() {
        final JsonObject payload = payload("", "", Map.of("victim", "Steve"));

        Assertions.assertThat(payload.has("content")).isFalse();
        Assertions.assertThat(embed(payload).has("thumbnail")).isFalse();
    }

    @Test
    void thumbnailsThatFillToNoUrlAreLeftOut() {
        Assertions.assertThat(embed(payload("", "{head}", Map.of("head", ""))).has("thumbnail"))
                .isFalse();
        Assertions.assertThat(embed(payload("", "https://heads.example/{victim}",
                Map.of("victim", "two words"))).has("thumbnail")).isFalse();
        Assertions.assertThat(embed(payload("", "{head}", Map.of("head", "ftp://x/y")))
                .has("thumbnail")).isFalse();
    }

    @Test
    void longContentIsCut() {
        final JsonObject payload = payload("x".repeat(2500), "", Map.of());

        Assertions.assertThat(payload.get("content").getAsString()).hasSize(2000);
    }
}
