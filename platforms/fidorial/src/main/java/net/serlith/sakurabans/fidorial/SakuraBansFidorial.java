package net.serlith.sakurabans.fidorial;

import fr.fidorial.command.argument.Arguments;
import fr.fidorial.plugin.Plugin;
import fr.fidorial.plugin.PluginContext;
import net.serlith.sakurabans.api.SakuraBansApi;
import net.serlith.sakurabans.core.SakuraBansCore;
import net.serlith.sakurabans.core.bootstrap.CoreBootstrap;
import net.serlith.sakurabans.core.bootstrap.CoreEnvironment;
import net.serlith.sakurabans.core.command.CommandActor;
import org.incendo.cloud.execution.ExecutionCoordinator;

public final class SakuraBansFidorial implements Plugin {

    private PluginContext ctx;
    private SakuraBansCore core;

    @Override
    public void onLoad(final PluginContext ctx) {
        this.ctx = ctx;
        this.core = CoreBootstrap.create(
                new CoreEnvironment(ctx.dataFolder(), ctx.logger(), false, System.getenv()));
    }

    @Override
    public void onEnable() {
        final FidorialPlatform platform = new FidorialPlatform(this.ctx);
        final FidorialCommandManager<CommandActor> commands = new FidorialCommandManager<>(
                this.ctx.meta().id(), this.ctx.server().commands(),
                ExecutionCoordinator.simpleCoordinator(), new FidorialSenderMapper(),
                this.ctx.logger());
        FidorialTokenArgument.register(commands.brigadierManager(), Arguments.arguments());
        this.core.commands().install(commands);
        this.core.start(platform);

        new FidorialChatListener(this.core.chatGate(), platform)
                .subscribe(this.ctx.events());
        new FidorialLoginListener(this.core.loginGate())
                .subscribe(this.ctx.events());

        this.ctx.services().register(SakuraBansApi.class, this.core.api(), this);
    }

    @Override
    public void onDisable() {
        this.core.stop();
        this.ctx.server().commands().unregisterNamespace(this.ctx.meta());
    }

}
