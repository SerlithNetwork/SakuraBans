package net.serlith.sakurabans.core.platform;

import net.kyori.adventure.audience.Audience;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface Platform {

    TaskScheduler scheduler();

    Optional<OnlinePlayer> player(UUID uuid);

    Collection<? extends OnlinePlayer> onlinePlayers();

    Audience console();

    void dispatchConsoleCommand(String command);

    /**
     * Runs a command as a player, with the player's permissions. False, and nothing is run,
     * when the player isn't online here.
     */
    boolean dispatchPlayerCommand(UUID player, String command);

    ServerIdentity serverIdentity();

    ProfileLookup profiles();

    boolean onlineMode();

    /** The platform's family, as the editor payload names it: {@code paper} or {@code velocity}. */
    String platformName();

    String platformVersion();
}
