package net.serlith.sakurabans.fidorial;

import com.mojang.brigadier.tree.LiteralCommandNode;
import fr.fidorial.command.CommandRegistry;
import fr.fidorial.command.CommandSource;
import lombok.RequiredArgsConstructor;
import net.serlith.sakurabans.core.command.CommandActor;
import org.incendo.cloud.Command;
import org.incendo.cloud.brigadier.CloudBrigadierCommand;
import org.incendo.cloud.component.CommandComponent;
import org.incendo.cloud.internal.CommandRegistrationHandler;
import org.jspecify.annotations.Nullable;

import java.util.Set;

@RequiredArgsConstructor
final class FidorialPluginRegistrationHandler<C extends CommandActor> implements
        CommandRegistrationHandler<C> {

    private final String namespace;
    private final CommandRegistry registry;
    private @Nullable FidorialCommandManager<C> manager = null;

    void initialize(final FidorialCommandManager<C> manager) {
        this.manager = manager;
    }

    @Override
    public boolean registerCommand(final Command<C> command) {
        if (this.manager == null) {
            throw new IllegalStateException("Manager not initialized");
        }

        final CommandComponent<C> component = command.rootComponent();
        final LiteralCommandNode<CommandSource> node = this.manager.brigadierManager()
                .literalBrigadierNodeFactory()
                .createNode(component.name(), command,
                        new CloudBrigadierCommand<>(this.manager, this.manager.brigadierManager()));
        final Set<String> aliases = Set.copyOf(component.alternativeAliases());
        this.registry.unregister(this.namespace, component.name());
        aliases.forEach(alias -> this.registry.unregister(this.namespace, alias));
        this.registry.register(this.namespace, node, aliases);
        return true;
    }

}
