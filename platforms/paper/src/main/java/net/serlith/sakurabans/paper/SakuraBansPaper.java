package net.serlith.sakurabans.paper;

import net.serlith.sakurabans.api.SakuraBansApi;
import net.serlith.sakurabans.core.SakuraBansCore;
import net.serlith.sakurabans.core.command.CommandActor;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.incendo.cloud.paper.PaperCommandManager;
import org.jspecify.annotations.Nullable;

public final class SakuraBansPaper extends JavaPlugin {

    private final @Nullable SakuraBansCore core;
    private final PaperCommandManager.@Nullable Bootstrapped<CommandActor> commands;

    /** Both null when the bootstrapper couldn't create the core (it logged why). */
    SakuraBansPaper(final @Nullable SakuraBansCore core,
            final PaperCommandManager.@Nullable Bootstrapped<CommandActor> commands) {
        this.core = core;
        this.commands = commands;
    }

    @Override
    public void onEnable() {
        final SakuraBansCore core = this.core;
        final PaperCommandManager.Bootstrapped<CommandActor> commands = this.commands;
        if (core == null || commands == null) {
            this.getComponentLogger().error(SakuraBansCore.NOT_RUNNING);
            return;
        }
        commands.onEnable();
        this.getServer().getMessenger().registerOutgoingPluginChannel(this,
                PaperNetworkKick.CHANNEL);
        final PaperPlatform platform = new PaperPlatform(this);
        // Never thrown out of here: Paper would unload the plugin and keep the commands the
        // bootstrapper registered, and their first use loads a class from the closed jar.
        if (!core.startOrReport(platform)) {
            return;
        }
        this.getServer().getPluginManager()
                .registerEvents(new PaperLoginListener(core.loginGate()), this);
        this.getServer().getPluginManager()
                .registerEvents(new PaperChatListener(core.chatGate(), platform), this);
        this.getServer().getServicesManager().register(SakuraBansApi.class, core.api(),
                this, ServicePriority.Normal);
        final PaperPlaceholders placeholders =
                new PaperPlaceholders(core, this.getServer().getPluginManager());
        this.getServer().getPluginManager().registerEvents(placeholders, this);
        placeholders.start();
    }

    @Override
    public void onDisable() {
        this.getServer().getServicesManager().unregisterAll(this);
        if (this.core != null) {
            this.core.stop();
        }
    }
}
