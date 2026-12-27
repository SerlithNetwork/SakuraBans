package net.serlith.sakurabans.core.notify;

import com.sun.net.httpserver.HttpServer;
import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.model.Visibility;
import net.serlith.sakurabans.api.punish.*;
import net.serlith.sakurabans.core.RecordingLogger;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.configuration.ReloadResult;
import net.serlith.sakurabans.core.message.Formats;
import net.serlith.sakurabans.core.sync.SyncPacket;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.net.ssl.SSLSession;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/** Discord webhooks against a local HTTP server. */
class WebhookServiceTest extends ServiceTest {

    private final List<String> received = new CopyOnWriteArrayList<>();
    /** Status codes to answer with, in order; 204 once empty. */
    private final Deque<Integer> answers = new ArrayDeque<>();
    private HttpServer server;
    private WebhookService webhooks;

    @BeforeEach
    void startServer() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(),
                0), 0);
        this.server.createContext("/api/webhooks/1/secret-token", exchange -> {
            try (InputStream body = exchange.getRequestBody()) {
                this.received.add(new String(body.readAllBytes(), StandardCharsets.UTF_8));
            }
            final Integer status;
            synchronized (this.answers) {
                status = this.answers.poll();
            }
            final int code = status == null ? 204 : status;
            if (code == 429) {
                exchange.getResponseHeaders().add("Retry-After", "0.05");
            }
            exchange.sendResponseHeaders(code, -1);
            exchange.close();
        });
        this.server.start();
        final String url = "http://127.0.0.1:" + this.server.getAddress().getPort()
                + "/api/webhooks/1/secret-token";
        final String yaml =
                """
                enabled: true
                url: "%s"
                username: Blossom
                routes:
                  ban:
                    title: "Ban #{display_id}"
                    color: "#ff0000"
                    description: "{victim} was banned by {operator}"
                    fields:
                      Reason: "{reason}"
                      Scope: "{scope}"
                  unban:
                    color: "#00ff00"
                    description: "{victim} was unbanned by {revoker}"
                  mute:
                    enabled: false
                  edit:
                    description: "{victim} edited: {edit}"
                """;
        Files.writeString(this.dir.resolve("webhooks.yml"), yaml.formatted(url));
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

    private Punishment punish(final PunishmentType type, final Visibility visibility) {
        return ((PunishResult.Success) this.service.punish(DraftPunishment.builder(type,
                        PlayerVictim.of(STEVE), MODERATOR).reason("x-ray \"diamonds\"").build(),
                        PunishOptions.builder().visibility(visibility).build()).join())
                .punishment();
    }

    @Test
    void punishmentsArePostedAsEmbedsOnlyWhereTheyHappened() {
        final Punishment ban = this.punish(PunishmentType.BAN, Visibility.NORMAL);
        eventually(() -> this.received.size() == 1);
        Assertions.assertThat(this.received.getFirst()).contains(
                "\"username\":\"Blossom\"",
                "\"title\":\"Ban #" + ban.displayId() + "\"",
                "\"description\":\"Steve was banned by Mod\"",
                "\"color\":16711680",
                "{\"name\":\"Reason\",\"value\":\"x-ray \\\"diamonds\\\"\",\"inline\":true}",
                "{\"name\":\"Scope\",\"value\":\"global\",\"inline\":true}");

        // Another instance's ban, a disabled route, silent and hidden ones: nothing.
        this.syncReceiver().handle(SyncPacket.PunishmentEnforcePacket.of(ban.id())).join();
        this.punish(PunishmentType.MUTE, Visibility.NORMAL);
        this.service.revoke(RevocationRequest.builder(RevocationTarget.ById.of(ban.id()),
                MODERATOR).visibility(Visibility.SILENT).build()).join();
        this.punish(PunishmentType.BAN, Visibility.HIDDEN);
        this.service.revoke(RevocationRequest.builder(RevocationTarget.ByVictim.of(
                PunishmentType.BAN, PlayerVictim.of(STEVE), null), MODERATOR)
                .visibility(Visibility.HIDDEN).build()).join();

        this.punish(PunishmentType.BAN, Visibility.NORMAL);
        this.service.revoke(RevocationRequest.builder(RevocationTarget.ByVictim.of(
                PunishmentType.BAN, PlayerVictim.of(STEVE), null), MODERATOR).build()).join();
        eventually(() -> this.received.size() == 3);
        Assertions.assertThat(this.received.getLast()).contains("unbanned by Mod",
                "\"color\":65280");
        Assertions.assertThat(this.received).hasSize(3);
    }

    @Test
    void flagsDecideTheMessageOfTheirOwnCommandOnly() {
        // Banned with --hide: nothing. Its edit and its public revocation come later and
        // have nothing to do with that flag.
        final Punishment hidden = this.punish(PunishmentType.BAN, Visibility.HIDDEN);
        Assertions.assertThat(this.service.edit(EditRequest.builder(hidden.id(),
                        PunishmentEdit.NewReason.of("lag machine"), MODERATOR).build()).join())
                .isInstanceOf(EditResult.Success.class);
        eventually(() -> this.received.size() == 1);
        Assertions.assertThat(this.received.getFirst())
                .contains("Steve edited: reason: lag machine");

        this.service.revoke(RevocationRequest.builder(RevocationTarget.ById.of(hidden.id()),
                MODERATOR).build()).join();
        eventually(() -> this.received.size() == 2);
        Assertions.assertThat(this.received.getLast()).contains("unbanned by Mod");

        // The same for a quiet one.
        final Punishment quiet = this.punish(PunishmentType.BAN, Visibility.QUIET);
        this.service.edit(EditRequest.builder(quiet.id(),
                PunishmentEdit.NewReason.of("dupe"), MODERATOR).build()).join();
        eventually(() -> this.received.size() == 3);
        Assertions.assertThat(this.received.getLast()).contains("Steve edited: reason: dupe");
        Assertions.assertThat(this.received).hasSize(3)
                .noneMatch(body -> body.contains("was banned"));
    }

    @Test
    void quietPunishmentsAndQuietRevocationsAreNeverPosted() {
        final Punishment quiet = this.punish(PunishmentType.BAN, Visibility.QUIET);
        this.service.revoke(RevocationRequest.builder(RevocationTarget.ById.of(quiet.id()),
                MODERATOR).visibility(Visibility.QUIET).build()).join();
        this.punish(PunishmentType.BAN, Visibility.NORMAL);
        eventually(() -> this.received.size() == 1);
        this.service.revoke(RevocationRequest.builder(RevocationTarget.ByVictim.of(
                PunishmentType.BAN, PlayerVictim.of(STEVE), null), MODERATOR)
                .visibility(Visibility.QUIET).build()).join();
        // A marker that is posted, so the quiet ones had their chance to go first.
        this.punish(PunishmentType.BAN, Visibility.NORMAL);
        eventually(() -> this.received.size() == 2);

        Assertions.assertThat(this.received).hasSize(2)
                .noneMatch(body -> body.contains("unbanned"));
    }

    @Test
    void rateLimitsAndServerErrorsAreRetriedClientErrorsAreNot() {
        synchronized (this.answers) {
            this.answers.addAll(List.of(429, 500, 204, 400));
        }
        this.punish(PunishmentType.BAN, Visibility.NORMAL);
        // 429, then 500 (retried after 1 s), then delivered.
        eventually(() -> this.received.size() == 3);
        this.service.revoke(RevocationRequest.builder(RevocationTarget.ByVictim.of(
                PunishmentType.BAN, PlayerVictim.of(STEVE), null), MODERATOR).build()).join();
        eventually(() -> this.received.size() == 4);
        eventually(() -> this.webhookWarnings().size() == 1);
        Assertions.assertThat(this.webhookWarnings()).singleElement()
                .satisfies(entry -> Assertions.assertThat(Arrays.deepToString(entry.arguments()))
                        .contains("127.0.0.1", "400").doesNotContain("secret-token"));
    }

    private List<RecordingLogger.Entry> webhookWarnings() {
        return this.log.entries("warn").stream()
                .filter(entry -> entry.format().contains("webhook on")).toList();
    }

    @Test
    void textsAreCutToTheirLimit() {
        Assertions.assertThat(WebhookService.cut("x".repeat(10), 5)).isEqualTo("xxxx…");
        Assertions.assertThat(WebhookService.cut("xxxxx", 5)).isEqualTo("xxxxx");
        // A surrogate pair is never split.
        Assertions.assertThat(WebhookService.cut("abc🌸z", 5)).isEqualTo("abc…");
    }

    @Test
    void retryAfterComesFromTheHeaderOrTheBody() {
        Assertions.assertThat(WebhookService.retryAfter(
                response(Map.of("Retry-After", List.of("2")), "")))
                .isEqualTo(Duration.ofSeconds(2));
        Assertions.assertThat(WebhookService.retryAfter(
                response(Map.of(), "{\"retry_after\": 0.25, \"global\": false}")))
                .isEqualTo(Duration.ofMillis(250));
        Assertions.assertThat(WebhookService.retryAfter(response(Map.of(), "<html>")))
                .isEqualTo(Duration.ofSeconds(1));
    }

    private static HttpResponse<String> response(final Map<String, List<String>> headers,
            final String body) {
        return new StubResponse(HttpHeaders.of(headers, (name, value) -> true), body);
    }

    private record StubResponse(HttpHeaders headers, String body)
            implements HttpResponse<String> {

        @Override
        public int statusCode() {
            return 429;
        }

        @Override
        public HttpRequest request() {
            return HttpRequest.newBuilder(this.uri()).build();
        }

        @Override
        public Optional<HttpResponse<String>> previousResponse() {
            return Optional.empty();
        }

        @Override
        public Optional<SSLSession> sslSession() {
            return Optional.empty();
        }

        @Override
        public URI uri() {
            return URI.create("http://127.0.0.1/");
        }

        @Override
        public HttpClient.Version version() {
            return HttpClient.Version.HTTP_1_1;
        }
    }
}
