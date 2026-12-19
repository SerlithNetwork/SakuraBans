package net.serlith.sakurabans.paper;

import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;
import io.papermc.paper.plugin.bootstrap.PluginProviderContext;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.serlith.sakurabans.core.SakuraBansCore;
import net.serlith.sakurabans.core.bootstrap.CoreBootstrap;
import net.serlith.sakurabans.core.bootstrap.CoreEnvironment;
import org.bukkit.plugin.java.JavaPlugin;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.jspecify.annotations.Nullable;

@SuppressWarnings("UnstableApiUsage")
public final class SakuraBansPaperBootstrap implements PluginBootstrap {

    private @Nullable SakuraBansCore core;

    public SakuraBansPaperBootstrap() {
    }

    @Override
    public void bootstrap(final BootstrapContext context) {
        final SakuraBansCore created = CoreBootstrap.create(new CoreEnvironment(
                context.getDataDirectory(), context.getLogger(), false, System.getenv()));
        final PaperCommandManager manager = new PaperCommandManager(context.getPluginMeta().getName(),
                ExecutionCoordinator.simpleCoordinator(), new PaperSenderMapper(), context.getLogger());
        PaperTokenArgument.register(manager.brigadierManager());
        created.commands().install(manager);
        context.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS,
                event -> manager.register(event.registrar()));
        this.core = created;
    }

    @Override
    public JavaPlugin createPlugin(final PluginProviderContext context) {
        final SakuraBansCore created = this.core;
        if (created == null) {
            throw new IllegalStateException("createPlugin was called before bootstrap");
        }
        return new SakuraBansPaper(created);
    }
}
