package net.serlith.sakurabans.paper;

import net.serlith.sakurabans.api.SakuraBansApi;
import net.serlith.sakurabans.core.SakuraBansCore;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

public final class SakuraBansPaper extends JavaPlugin {

    private final SakuraBansCore core;

    SakuraBansPaper(final SakuraBansCore core) {
        this.core = core;
    }

    @Override
    public void onEnable() {
        this.getServer().getMessenger().registerOutgoingPluginChannel(this,
                PaperNetworkKick.CHANNEL);
        final PaperPlatform platform = new PaperPlatform(this);
        this.core.start(platform);
        this.getServer().getPluginManager()
                .registerEvents(new PaperLoginListener(this.core.loginGate()), this);
        this.getServer().getPluginManager()
                .registerEvents(new PaperChatListener(this.core.chatGate(), platform), this);
        this.getServer().getServicesManager().register(SakuraBansApi.class, this.core.api(),
                this, ServicePriority.Normal);
        final PaperPlaceholders placeholders =
                new PaperPlaceholders(this.core, this.getServer().getPluginManager());
        this.getServer().getPluginManager().registerEvents(placeholders, this);
        placeholders.start();
    }

    @Override
    public void onDisable() {
        this.getServer().getServicesManager().unregisterAll(this);
        this.core.stop();
    }
}
