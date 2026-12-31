package net.serlith.sakurabans.core.platform;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;

import java.net.InetAddress;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface OnlinePlayer extends Audience {

    UUID uuid();

    String name();

    /** The name the platform shows for the player (a nickname, a prefix); else the name. */
    Component displayName();

    InetAddress address();

    Optional<String> currentServer();

    boolean hasPermission(String node);

    Optional<Locale> locale();

    void disconnect(Component reason);

    default void disconnectFromNetwork(final Component reason) {
        this.disconnect(reason);
    }

    boolean showNotice(Component title, Component body, Component button);

    CompletableFuture<Boolean> connect(String server);
}
