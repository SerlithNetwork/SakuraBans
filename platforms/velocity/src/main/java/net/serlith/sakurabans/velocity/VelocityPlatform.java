package net.serlith.sakurabans.velocity;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.serlith.sakurabans.core.platform.*;
import net.serlith.sakurabans.core.util.Futures;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

final class VelocityPlatform implements Platform {

    private final ProxyServer proxy;
    private final ComponentLogger logger;
    private final TaskScheduler scheduler;
    private final ServerIdentity identity;
    private final VelocityNotices notices;

    VelocityPlatform(final ProxyServer proxy, final ComponentLogger logger,
            final VelocityNotices notices) {
        this.proxy = proxy;
        this.logger = logger;
        this.notices = notices;
        this.scheduler = new VelocityTaskScheduler(proxy);
        this.identity = new VelocityServerIdentity(proxy);
    }

    @Override
    public TaskScheduler scheduler() {
        return this.scheduler;
    }

    @Override
    public Optional<OnlinePlayer> player(final UUID uuid) {
        return this.proxy.getPlayer(uuid)
                .map(player -> new VelocityOnlinePlayer(this.proxy, player, this.notices));
    }

    OnlinePlayer online(final Player player) {
        return new VelocityOnlinePlayer(this.proxy, player, this.notices);
    }

    @Override
    public Collection<? extends OnlinePlayer> onlinePlayers() {
        return this.proxy.getAllPlayers().stream()
                .map(player -> new VelocityOnlinePlayer(this.proxy, player, this.notices))
                .toList();
    }

    @Override
    public Audience console() {
        return this.proxy.getConsoleCommandSource();
    }

    @Override
    public void dispatchConsoleCommand(final String command) {
        Futures.logged(this.proxy.getCommandManager()
                .executeAsync(this.proxy.getConsoleCommandSource(), command),
                this.logger, "run the console command '" + command + "'");
    }

    @Override
    public boolean dispatchPlayerCommand(final UUID uuid, final String command) {
        final Optional<Player> player = this.proxy.getPlayer(uuid);
        player.ifPresent(online -> Futures.logged(this.proxy.getCommandManager()
                        .executeAsync(online, command),
                this.logger, "run the command '" + command + "' as " + online.getUsername()));
        return player.isPresent();
    }

    @Override
    public ServerIdentity serverIdentity() {
        return this.identity;
    }

    /** Velocity has no profile lookup: a proxy resolves only names it has seen. */
    @Override
    public ProfileLookup profiles() {
        return ProfileLookup.NONE;
    }

    @Override
    public boolean onlineMode() {
        return this.proxy.getConfiguration().isOnlineMode();
    }

    @Override
    public String platformName() {
        return "velocity";
    }

    @Override
    public String platformVersion() {
        return this.proxy.getVersion().getName() + " " + this.proxy.getVersion().getVersion();
    }
}
