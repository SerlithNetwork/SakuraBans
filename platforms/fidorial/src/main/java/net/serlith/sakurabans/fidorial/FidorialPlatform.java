package net.serlith.sakurabans.fidorial;

import fr.fidorial.entity.player.Player;
import fr.fidorial.plugin.PluginContext;
import lombok.RequiredArgsConstructor;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.serlith.sakurabans.core.platform.*;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

@RequiredArgsConstructor
final class FidorialPlatform implements Platform {

    private final PluginContext ctx;
    private final FidorialTaskScheduler scheduler;
    private final ServerIdentity identity;
    private final ProfileLookup profiles;

    FidorialPlatform(final PluginContext ctx) {
        this.ctx = ctx;
        this.identity = new FidorialServerIdentity();
        this.scheduler = new FidorialTaskScheduler(ctx);
        this.profiles = new FidorialProfileLookup(ctx);
    }

    @Override
    public TaskScheduler scheduler() {
        return this.scheduler;
    }

    @Override
    public Optional<OnlinePlayer> player(UUID uuid) {
        return this.ctx.server().players().get(uuid)
                .map(player -> new FidorialOnlinePlayer(player, this.scheduler));
    }

    @Override
    public Collection<? extends OnlinePlayer> onlinePlayers() {
        return this.ctx.server().players().online().stream()
                .map(player -> new FidorialOnlinePlayer(player, this.scheduler))
                .toList();
    }

    @Override
    public Audience console() {
        return this.ctx.server().console();
    }

    @Override
    public void dispatchConsoleCommand(String command) {
        this.ctx.server().commands()
                .dispatchAsync(this.ctx.server().console().commandSource(), command);
    }

    @Override
    public boolean dispatchPlayerCommand(UUID uuid, String command) {
        final var player = this.ctx.server().players().get(uuid);
        player.ifPresent(online -> this.ctx.server().commands()
                .dispatchAsync(online.commandSource(), command));
        return player.isPresent();
    }

    @Override
    public ServerIdentity serverIdentity() {
        return this.identity;
    }

    @Override
    public ProfileLookup profiles() {
        return this.profiles;
    }

    @Override
    public boolean onlineMode() {
        return true;
    }

    @Override
    public String platformName() {
        return "fidorial";
    }

    @Override
    public String platformVersion() {
        return this.ctx.server().buildSpecification().apiVersion();
    }

    OnlinePlayer online(final Player player) {
        return new FidorialOnlinePlayer(player, this.scheduler);
    }

    private static class ConsoleAudience implements Audience {

        private static final ComponentLogger LOGGER = ComponentLogger.logger();

        @Override
        public void sendMessage(Component message) {
            LOGGER.info(message);
        }

    }

}
