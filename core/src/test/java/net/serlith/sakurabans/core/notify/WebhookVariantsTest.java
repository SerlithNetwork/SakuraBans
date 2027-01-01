package net.serlith.sakurabans.core.notify;

import com.sun.net.httpserver.HttpServer;
import net.serlith.sakurabans.api.model.AddressVictim;
import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.model.Victim;
import net.serlith.sakurabans.api.model.Visibility;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.configuration.ReloadResult;
import net.serlith.sakurabans.core.configuration.settings.WebhookSettings;
import net.serlith.sakurabans.core.message.Formats;
import org.assertj.core.api.Assertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/** The optional routes of an event: {@code -silent}, {@code -ip} and {@code -temporary}. */
class WebhookVariantsTest extends ServiceTest {

    private final List<String> received = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private WebhookService webhooks;

    @BeforeEach
    void startServer() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(),
                0), 0);
        this.server.createContext("/hook", exchange -> {
            try (InputStream body = exchange.getRequestBody()) {
                this.received.add(new String(body.readAllBytes(), StandardCharsets.UTF_8));
            }
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        this.server.start();
        final String yaml =
                """
                enabled: true
                include-silent: true
                url: "http://127.0.0.1:%d/hook"
                routes:
                  ban:
                    title: "Ban"
                    color: "#ff0000"
                    description: "{victim} banned"
                    fields:
                      Reason: "{reason}"
                  ban-silent:
                    title: "Silent ban"
                  ban-ip:
                    description: "address {victim} banned"
                    fields: {}
                  ban-temporary:
                    title: "Temporary ban"
                  mute:
                    title: "Mute"
                  mute-temporary:
                    enabled: false
                  kick:
                    title: "Kick"
                """;
        Files.writeString(this.dir.resolve("webhooks.yml"),
                yaml.formatted(this.server.getAddress().getPort()));
        Assertions.assertThat(this.config.reload()).isInstanceOf(ReloadResult.Reloaded.class);
        this.webhooks = new WebhookService(this.bus, this.config, this.messages,
                this.placeholders, new Formats(this.messages, this.config), this.scopes,
                this.names, this.executors, this.clock, this.log.logger());
        this.webhooks.start();
        this.names.put(STEVE, "Steve");
    }

    @AfterEach
    void stopServer() {
        this.webhooks.stop();
        this.server.stop(0);
    }

    private void punish(final PunishmentType type, final Victim victim,
            final @Nullable Duration duration, final Visibility visibility) {
        Assertions.assertThat(this.service.punish(DraftPunishment.builder(type, victim,
                        CONSOLE).reason("x-ray").duration(duration).build(),
                PunishOptions.builder().visibility(visibility).build()).join())
                .isInstanceOf(PunishResult.Success.class);
    }

    private String next() {
        final int before = this.received.size();
        eventually(() -> this.received.size() > before);
        return this.received.getLast();
    }

    @Test
    void variantsTakeWhatTheyLeaveOutFromTheirEvent() {
        final WebhookSettings settings = this.config.webhooks();
        final WebhookSettings.Route silent = settings.route("ban", true, false, false)
                .orElseThrow();

        Assertions.assertThat(silent.title()).isEqualTo("Silent ban");
        Assertions.assertThat(silent.description()).isEqualTo("{victim} banned");
        Assertions.assertThat(silent.color()).isEqualTo(0xff0000);
        Assertions.assertThat(silent.fields()).hasSize(1);
        // A key it has replaces the event's whole value.
        Assertions.assertThat(settings.route("ban", false, true, false).orElseThrow().fields())
                .isEmpty();
    }

    @Test
    void unsetVariantKeysReadAsTheirEvents() {
        Assertions.assertThat(this.config.value("webhooks:routes.ban-silent.title"))
                .contains("Silent ban");
        Assertions.assertThat(this.config.value("webhooks:routes.ban-silent.color"))
                .contains("#ff0000");
        Assertions.assertThat(this.config.fileValue("webhooks:routes.ban-temporary.description"))
                .contains("{victim} banned");
        // A route no file has: its event's, down to the defaults.
        Assertions.assertThat(this.config.value("webhooks:routes.kick-silent.title"))
                .contains("Kick");
        Assertions.assertThat(this.config.defaultValue("webhooks:routes.unban-ip.title"))
                .isEqualTo(this.config.defaultValue("webhooks:routes.unban.title"))
                .isPresent();
    }

    @Test
    void theFirstVariantThatAppliesIsUsed() {
        final WebhookSettings settings = this.config.webhooks();

        Assertions.assertThat(settings.route("ban", true, true, true).orElseThrow().title())
                .isEqualTo("Silent ban");
        Assertions.assertThat(settings.route("ban", false, true, true).orElseThrow()
                .description()).isEqualTo("address {victim} banned");
        Assertions.assertThat(settings.route("ban", false, false, true).orElseThrow().title())
                .isEqualTo("Temporary ban");
        Assertions.assertThat(settings.route("ban", false, false, false).orElseThrow().title())
                .isEqualTo("Ban");
        // No such route: the event's.
        Assertions.assertThat(settings.route("mute", false, true, false).orElseThrow().title())
                .isEqualTo("Mute");
        Assertions.assertThat(settings.route("mute", true, false, false).orElseThrow().title())
                .isEqualTo("Mute");
        // A variant that is switched off posts nothing.
        Assertions.assertThat(settings.route("mute", false, false, true)).isEmpty();
        // An event without that variant ignores it.
        Assertions.assertThat(settings.route("kick", false, true, true).orElseThrow().title())
                .isEqualTo("Kick");
    }

    @Test
    void punishmentsGoToTheRouteOfWhatTheyAre() {
        this.punish(PunishmentType.BAN, PlayerVictim.of(STEVE), Duration.ofDays(1),
                Visibility.NORMAL);
        Assertions.assertThat(this.next()).contains("\"title\":\"Temporary ban\"");

        this.punish(PunishmentType.BAN, AddressVictim.of(this.home), Duration.ofDays(1),
                Visibility.NORMAL);
        Assertions.assertThat(this.next()).contains("address ", " banned");

        this.punish(PunishmentType.BAN, PlayerVictim.of(ALEX), null, Visibility.SILENT);
        Assertions.assertThat(this.next()).contains("\"title\":\"Silent ban\"");

        this.punish(PunishmentType.MUTE, PlayerVictim.of(STEVE), Duration.ofHours(1),
                Visibility.NORMAL);
        this.punish(PunishmentType.MUTE, PlayerVictim.of(UUID.randomUUID()), null,
                Visibility.NORMAL);
        Assertions.assertThat(this.next()).contains("\"title\":\"Mute\"");
        Assertions.assertThat(this.received).hasSize(4);
    }

    @Test
    void silentRoutesPostNothingWithoutIncludeSilent() throws IOException {
        final Path file = this.dir.resolve("webhooks.yml");
        Files.writeString(file, Files.readString(file).replace("include-silent: true",
                "include-silent: false"));
        Assertions.assertThat(this.config.reload()).isInstanceOf(ReloadResult.Reloaded.class);

        Assertions.assertThat(this.config.webhooks().route("ban", true, false, false)).isEmpty();
        Assertions.assertThat(this.config.webhooks().route("ban", false, false, false))
                .isPresent();
    }
}
