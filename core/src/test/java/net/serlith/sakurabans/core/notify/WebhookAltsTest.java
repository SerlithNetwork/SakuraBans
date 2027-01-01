package net.serlith.sakurabans.core.notify;

import com.sun.net.httpserver.HttpServer;
import net.serlith.sakurabans.api.event.EventPriority;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.configuration.ReloadResult;
import net.serlith.sakurabans.core.event.SakuraAltsJoinedEvent;
import net.serlith.sakurabans.core.message.Formats;
import net.serlith.sakurabans.core.sync.SyncPacket;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** The {@code alts} route: the staff notice of a join with alts, as a webhook. */
class WebhookAltsTest extends ServiceTest {

    private final List<String> received = new CopyOnWriteArrayList<>();
    private final List<SakuraAltsJoinedEvent> joined = new CopyOnWriteArrayList<>();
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
                url: "http://127.0.0.1:%d/hook"
                routes:
                  alts:
                    enabled: true
                    title: "Alts"
                    description: "{victim} ({uuid}) joined with {count} alts: {alts}"
                """;
        Files.writeString(this.dir.resolve("webhooks.yml"),
                yaml.formatted(this.server.getAddress().getPort()));
        Assertions.assertThat(this.config.reload()).isInstanceOf(ReloadResult.Reloaded.class);
        this.webhooks = new WebhookService(this.bus, this.config, this.messages,
                this.placeholders, new Formats(this.messages, this.config), this.scopes,
                this.names, this.executors, this.clock, this.log.logger());
        this.webhooks.start();
        this.bus.subscribe(SakuraAltsJoinedEvent.class, EventPriority.MONITOR, this.joined::add);
    }

    @AfterEach
    void stopServer() {
        this.webhooks.stop();
        this.server.stop(0);
    }

    @Test
    void joinsWithAltsArePosted() {
        this.bus.post(new SakuraAltsJoinedEvent(STEVE, "Steve", List.of("Alex", "Bob"), 5));

        eventually(() -> this.received.size() == 1);
        Assertions.assertThat(this.received.getFirst()).contains("\"title\":\"Alts\"",
                "Steve (" + STEVE + ") joined with 5 alts: Alex, Bob");
    }

    @Test
    void theNoticeOfThisServerRaisesItOncePerThrottle() {
        this.notifications.joinedWithAlts(STEVE, "Steve", List.of(), List.of(), 20, null);
        this.notifications.joinedWithAlts(STEVE, "Steve", List.of(), List.of(), 20, null);

        Assertions.assertThat(this.joined).singleElement().satisfies(event -> {
            Assertions.assertThat(event.name()).isEqualTo("Steve");
            Assertions.assertThat(event.count()).isZero();
        });
    }

    @Test
    void joinsHiddenFromStaffAreStillRaised() {
        // Null: staff without alts.viewhidden hear nothing. Who reads the channel is the
        // owner's to set up.
        this.notifications.joinedWithAlts(STEVE, "Steve", List.of(), null, 20, null);

        Assertions.assertThat(this.joined).singleElement()
                .satisfies(event -> Assertions.assertThat(event.uuid()).isEqualTo(STEVE));
    }

    @Test
    void otherServersNoticesRaiseNothing() {
        this.notifications.altsJoinReceived(new SyncPacket.AltsJoinPacket(ALEX, "Alex",
                new SyncPacket.AltsJoinPacket.Alts(1, List.of()),
                new SyncPacket.AltsJoinPacket.Alts(1, List.of()), null));

        Assertions.assertThat(this.joined).isEmpty();
    }
}
