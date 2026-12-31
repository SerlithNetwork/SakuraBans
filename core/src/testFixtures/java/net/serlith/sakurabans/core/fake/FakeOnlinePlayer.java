package net.serlith.sakurabans.core.fake;

import net.kyori.adventure.text.Component;
import net.serlith.sakurabans.core.platform.OnlinePlayer;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

public final class FakeOnlinePlayer implements OnlinePlayer {

    private final UUID uuid;
    private final String name;
    private final InetAddress address;
    private final @Nullable Locale locale;
    private final AtomicReference<@Nullable String> currentServer;
    private final Set<String> permissions = ConcurrentHashMap.newKeySet();
    private final List<Component> messages = new CopyOnWriteArrayList<>();
    private final List<Notice> notices = new CopyOnWriteArrayList<>();
    private volatile boolean dialogs;
    private final AtomicReference<@Nullable Component> disconnectReason = new AtomicReference<>();
    private volatile boolean networkKicked;
    private final FakePlatform platform;
    private final AtomicReference<@Nullable Component> displayName = new AtomicReference<>();

    FakeOnlinePlayer(final FakePlatform platform, final UUID uuid, final String name,
            final InetAddress address, final @Nullable Locale locale,
            final @Nullable String currentServer) {
        this.platform = platform;
        this.uuid = uuid;
        this.name = name;
        this.address = address;
        this.locale = locale;
        this.currentServer = new AtomicReference<>(currentServer);
    }

    @Override
    public UUID uuid() {
        return this.uuid;
    }

    @Override
    public String name() {
        return this.name;
    }

    @Override
    public Component displayName() {
        final Component shown = this.displayName.get();
        return shown != null ? shown : Component.text(this.name);
    }

    public FakeOnlinePlayer displayName(final Component shown) {
        this.displayName.set(shown);
        return this;
    }

    @Override
    public InetAddress address() {
        return this.address;
    }

    @Override
    public Optional<String> currentServer() {
        return Optional.ofNullable(this.currentServer.get());
    }

    @Override
    public boolean hasPermission(final String node) {
        return this.permissions.contains(node);
    }

    @Override
    public Optional<Locale> locale() {
        return Optional.ofNullable(this.locale);
    }

    @Override
    public void disconnect(final Component reason) {
        this.platform.scheduler().runForPlayer(this.uuid, () -> {
            this.disconnectReason.set(reason);
            this.platform.leave(this.uuid);
        });
    }

    @Override
    public void disconnectFromNetwork(final Component reason) {
        this.networkKicked = true;
        this.disconnect(reason);
    }

    public boolean networkKicked() {
        return this.networkKicked;
    }

    @Override
    public CompletableFuture<Boolean> connect(final String server) {
        if (!this.platform.accepts(server)) {
            return CompletableFuture.completedFuture(false);
        }
        this.currentServer.set(server);
        return CompletableFuture.completedFuture(true);
    }

    @Override
    public boolean showNotice(final Component title, final Component body,
            final Component button) {
        if (!this.dialogs) {
            return false;
        }
        this.notices.add(new Notice(title, body, button));
        return true;
    }

    @Override
    public void sendMessage(final Component message) {
        this.messages.add(message);
    }

    public FakeOnlinePlayer grant(final String... nodes) {
        this.permissions.addAll(List.of(nodes));
        return this;
    }

    /** Whether {@link #showNotice} shows notices (off by default, as on a platform without). */
    public FakeOnlinePlayer dialogs(final boolean dialogs) {
        this.dialogs = dialogs;
        return this;
    }

    public List<Notice> notices() {
        return List.copyOf(this.notices);
    }

    public List<Component> messages() {
        return List.copyOf(this.messages);
    }

    public Optional<Component> disconnectReason() {
        return Optional.ofNullable(this.disconnectReason.get());
    }

    public record Notice(Component title, Component body, Component button) {
    }
}
