package net.serlith.sakurabans.fidorial;

import fr.fidorial.command.CommandSource;
import fr.fidorial.command.ConsoleCommandSender;
import fr.fidorial.entity.player.Player;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.identity.Identity;
import net.serlith.sakurabans.core.command.CommandActor;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@RequiredArgsConstructor
final class FidorialCommandActor implements CommandActor {

    @Getter
    private final CommandSource source;

    @Override
    public Audience audience() {
        return this.source.sender();
    }

    @Override
    public String name() {
        return this.source.sender().name();
    }

    @Override
    public Optional<UUID> uuid() {
        if (this.source.sender() instanceof Player player) {
            return Optional.of(player.uuid());
        }
        return Optional.empty();
    }

    @Override
    public boolean console() {
        return this.source.sender() instanceof ConsoleCommandSender;
    }

    @Override
    public boolean hasPermission(String node) {
        return this.source.sender().hasPermission(node);
    }

    @Override
    public Optional<Locale> locale() {
        if (this.source.sender() instanceof Player player) {
            return player.get(Identity.LOCALE);
        }
        return Optional.empty();
    }

    @Override
    public Optional<String> currentServer() {
        return Optional.empty();
    }

}
