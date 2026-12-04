package net.serlith.sakurabans.core.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.serlith.sakurabans.core.concurrent.Lifecycle;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.message.MessageService;
import net.serlith.sakurabans.core.util.Futures;

import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLTransientConnectionException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

public final class CommandRunner {

    private final Lifecycle lifecycle;
    private final MessageService messages;
    private final ComponentLogger logger;

    public CommandRunner(final Lifecycle lifecycle, final MessageService messages,
            final ComponentLogger logger) {
        this.lifecycle = lifecycle;
        this.messages = messages;
        this.logger = logger;
    }

    public CompletableFuture<Void> run(final CommandActor actor,
            final Supplier<? extends CompletableFuture<?>> work) {
        if (!this.lifecycle.running()) {
            this.send(actor, this.lifecycle.startFailed() ? MessageKey.ERROR_START_FAILED
                    : MessageKey.ERROR_NOT_READY);
            return CompletableFuture.completedFuture(null);
        }
        CompletableFuture<?> future;
        try {
            future = work.get();
        } catch (final RuntimeException e) {
            future = CompletableFuture.failedFuture(e);
        }
        return future.handle((ignored, failure) -> {
            if (failure != null) {
                this.internalError(actor, Futures.unwrap(failure));
            }
            return null;
        });
    }

    /**
     * After a failed start no command runs: true, and the sender is told (not while they only
     * ask for suggestions).
     */
    public boolean refuseAfterFailedStart(final CommandActor actor, final boolean tell) {
        if (!this.lifecycle.startFailed()) {
            return false;
        }
        if (tell) {
            this.send(actor, MessageKey.ERROR_START_FAILED);
        }
        return true;
    }

    public void internalError(final CommandActor actor, final Throwable failure) {
        final String incident = HexFormat.of().toHexDigits(ThreadLocalRandom.current().nextInt());
        this.logger.error("Command by {} failed (incident {})", actor.name(), incident, failure);
        this.send(actor, connectionFailure(failure) ? MessageKey.ERROR_DATABASE_TIMEOUT
                : MessageKey.ERROR_INTERNAL, Placeholder.unparsed("id", incident));
    }

    /**
     * No connection within the pool's timeout, or one that was lost: the two JDBC classes, and
     * SQLSTATE class 08 for the drivers that throw their own type (PostgreSQL).
     */
    static boolean connectionFailure(final Throwable failure) {
        Throwable current = failure;
        // A bound: a cause chain may loop.
        for (int depth = 0; current != null && depth < 32; depth++) {
            if (current instanceof SQLTransientConnectionException
                    || current instanceof SQLNonTransientConnectionException) {
                return true;
            }
            if (current instanceof SQLException sql && sql.getSQLState() != null
                    && sql.getSQLState().startsWith("08")) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    public void send(final CommandActor actor, final MessageKey key,
            final TagResolver... resolvers) {
        actor.audience().sendMessage(this.render(actor, key, resolvers));
    }

    public Component render(final CommandActor actor, final MessageKey key,
            final TagResolver... resolvers) {
        return this.messages.render(key, this.locale(actor), resolvers);
    }

    public Locale locale(final CommandActor actor) {
        return actor.locale().orElseGet(this.messages::defaultLocale);
    }
}
