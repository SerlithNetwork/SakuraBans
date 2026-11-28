package net.serlith.sakurabans.paper;

import net.serlith.sakurabans.core.platform.TaskScheduler;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.UUID;

final class PaperTaskScheduler implements TaskScheduler {

    private final Plugin plugin;

    PaperTaskScheduler(final Plugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void runGlobal(final Runnable task) {
        this.plugin.getServer().getGlobalRegionScheduler().execute(this.plugin, task);
    }

    @Override
    public void runForPlayer(final UUID uuid, final Runnable task) {
        final Player player = this.plugin.getServer().getPlayer(uuid);
        if (player != null) {
            this.runFor(player, task);
        }
    }

    boolean runFor(final Player player, final Runnable task) {
        return player.getScheduler().run(this.plugin, ignored -> task.run(), null) != null;
    }

    boolean runLater(final Player player, final long ticks, final Runnable task) {
        return player.getScheduler().runDelayed(this.plugin, ignored -> task.run(), null,
                ticks) != null;
    }

    Plugin plugin() {
        return this.plugin;
    }

}
