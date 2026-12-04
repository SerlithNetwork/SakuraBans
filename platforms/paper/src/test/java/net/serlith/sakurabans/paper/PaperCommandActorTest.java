package net.serlith.sakurabans.paper;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.serlith.sakurabans.api.model.ConsoleOperator;
import net.serlith.sakurabans.core.command.CommandActor;
import net.serlith.sakurabans.core.permission.PermissionService;
import org.assertj.core.api.Assertions;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

/** The console, RCON and a player are told apart by their sender. */
class PaperCommandActorTest {

    @SuppressWarnings("unchecked")
    private static <T> T proxy(final Class<T> type, final java.util.function.Function<String,
            Object> answer) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (proxy, method, arguments) -> answer.apply(method.getName()));
    }

    private static PaperCommandActor actor(final CommandSender sender) {
        final CommandSourceStack source = proxy(CommandSourceStack.class, method -> {
            if (!method.equals("getSender")) {
                throw new UnsupportedOperationException(method);
            }
            return sender;
        });
        return new PaperCommandActor(source);
    }

    private static CommandSender sender(final Class<? extends CommandSender> type) {
        return proxy(type, method -> {
            throw new UnsupportedOperationException(method);
        });
    }

    @Test
    void theConsoleIsTheConsole() {
        final PaperCommandActor actor = actor(sender(ConsoleCommandSender.class));

        Assertions.assertThat(actor.console()).isTrue();
        Assertions.assertThat(actor.actorSource()).isEqualTo(CommandActor.SOURCE_CONSOLE);
    }

    @Test
    void remoteConsoleIsConsoleWithItsOwnSource() {
        final PaperCommandActor actor = actor(sender(RemoteConsoleCommandSender.class));

        Assertions.assertThat(actor.console()).isTrue();
        Assertions.assertThat(actor.asOperator()).isEqualTo(ConsoleOperator.INSTANCE);
        Assertions.assertThat(actor.actorSource()).isEqualTo("rcon");
        Assertions.assertThat(PermissionService.console(actor.asActor())).isTrue();
    }

    @Test
    void playersAreNotConsoles() {
        final PaperCommandActor actor = actor(sender(Player.class));

        Assertions.assertThat(actor.console()).isFalse();
        Assertions.assertThat(actor.actorSource()).isEqualTo(CommandActor.SOURCE_IN_GAME);
    }
}
