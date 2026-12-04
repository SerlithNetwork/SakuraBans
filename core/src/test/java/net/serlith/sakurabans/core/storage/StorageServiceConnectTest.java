package net.serlith.sakurabans.core.storage;

import net.serlith.sakurabans.core.RecordingLogger;
import net.serlith.sakurabans.core.TestConfig;
import net.serlith.sakurabans.core.concurrent.SakuraExecutors;
import net.serlith.sakurabans.core.util.ReleaseChannel;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** The start against a database server that isn't there, or is there and never answers. */
class StorageServiceConnectTest {

    private static final Duration WINDOW = Duration.ofSeconds(3);

    @TempDir
    private Path dir;

    private final RecordingLogger log = new RecordingLogger();
    private final SakuraExecutors executors = new SakuraExecutors(failure -> { });
    private final List<Socket> held = new CopyOnWriteArrayList<>();

    @AfterEach
    void close() throws IOException {
        this.executors.close();
        for (final Socket socket : this.held) {
            socket.close();
        }
    }

    private StorageService service(final int port, final String extra) throws IOException {
        Files.writeString(this.dir.resolve("storage.yml"),
                """
                type: POSTGRESQL
                host: 127.0.0.1
                port: %d
                database: sakurabans
                username: sakura
                password: sakura
                table-prefix: sb_
                address-hash-key: 'connect-tests-address-hash-key-0123456789'
                pool:
                  connection-timeout: 1s
                %s
                """.formatted(port, extra));
        return new StorageService(this.dir, TestConfig.load(this.dir, "", this.log),
                new SchemaManager(this.log.logger(), ReleaseChannel.current()),
                new AddressHasher(), this.executors, this.log.logger(), WINDOW);
    }

    /** Accepts every connection and says nothing, like a paused database container. */
    private ServerSocket silentServer() throws IOException {
        final ServerSocket server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread.ofVirtual().start(() -> {
            try {
                while (true) {
                    this.held.add(server.accept());
                }
            } catch (final IOException e) {
                // Closed by the test.
            }
        });
        return server;
    }

    private static int closedPort() throws IOException {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return server.getLocalPort();
        }
    }

    private void givesUpWithinTheWindow(final StorageService storage) {
        final long started = System.nanoTime();

        Assertions.assertThatThrownBy(storage::start).isInstanceOf(StorageException.class)
                .hasMessageContaining("Can't connect to the POSTGRESQL database")
                .hasMessageContaining("no answer within " + WINDOW.toSeconds() + " s");

        final Duration took = Duration.ofNanos(System.nanoTime() - started);
        Assertions.assertThat(took).isBetween(WINDOW.minusMillis(200), WINDOW.plusSeconds(5));
        Assertions.assertThat(storage.running()).isFalse();
    }

    @Test
    void anUnreachableDatabaseIsTriedAgainForTheWindowWithOneLine() throws Exception {
        final StorageService storage = this.service(closedPort(), "");

        this.givesUpWithinTheWindow(storage);

        Assertions.assertThat(this.log.entries("warn").stream()
                .map(RecordingLogger.Entry::format)
                .filter(line -> line.contains("Waiting for the database, up to 3 s")))
                .hasSize(1);
    }

    @Test
    void databasesThatAcceptTheConnectionAndNeverAnswerAreBoundedToo() throws Exception {
        try (ServerSocket server = this.silentServer()) {
            this.givesUpWithinTheWindow(this.service(server.getLocalPort(), ""));
            Assertions.assertThat(this.held).isNotEmpty();
        }
    }

    @Test
    void theWindowEndsAnAttemptTheDriverWouldWaitForWithoutLimit() throws Exception {
        try (ServerSocket server = this.silentServer()) {
            // The owner's property wins over ours: the driver's default, no limit.
            this.givesUpWithinTheWindow(this.service(server.getLocalPort(),
                    "properties:\n  loginTimeout: '0'"));
            Assertions.assertThat(this.held).as("one attempt, ended by the window")
                    .hasSize(1);
        }
    }
}
