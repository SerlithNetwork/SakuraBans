package net.serlith.sakurabans.core.command;

import net.kyori.adventure.audience.Audience;
import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.core.model.ActorSources;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

public interface CommandActor {

    String SOURCE_IN_GAME = ActorSources.IN_GAME;
    String SOURCE_CONSOLE = ActorSources.CONSOLE;
    String SOURCE_RCON = ActorSources.RCON;

    Audience audience();

    String name();

    Optional<UUID> uuid();

    boolean console();

    boolean hasPermission(String node);

    Optional<Locale> locale();

    Optional<String> currentServer();

    default Operator asOperator() {
        if (this.console()) {
            return ConsoleOperator.INSTANCE;
        }
        return this.uuid()
                .<Operator>map(uuid -> PlayerOperator.of(uuid, this.name()))
                .orElseGet(() -> CustomOperator.of(this.name(), null));
    }

    /** What the audit log records as the source of this actor's actions. */
    default String actorSource() {
        return this.console() ? SOURCE_CONSOLE : SOURCE_IN_GAME;
    }

    default Actor asActor() {
        return Actor.of(this.asOperator(), this.actorSource());
    }

}
