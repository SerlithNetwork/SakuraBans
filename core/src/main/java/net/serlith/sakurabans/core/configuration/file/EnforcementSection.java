package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import net.serlith.sakurabans.api.model.AddressStrictness;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@Getter
@ConfigSerializable
public final class EnforcementSection {

    @Comment("How far address bans reach through shared addresses:\n"
            + "- LENIENT: that address only.\n"
            + "- NORMAL: accounts that joined from it.\n"
            + "- STERN: one more hop.\n"
            + "- STRICT: as STERN, and player bans also cover all of the player's addresses.")
    private AddressStrictness addressStrictness = AddressStrictness.NORMAL;

    @Comment("Whether /ban also bans the player's current address unless told otherwise.")
    private boolean compositeByDefault;

    @Comment("Commands a muted player can't use, without the slash.\n"
            + "- An entry also matches under any namespace: msg blocks essentials:msg.\n"
            + "- * matches any text ('e*', 'minecraft:*'). Quote an entry that starts with *.\n"
            + "- Aliases are not resolved, so list every label.")
    private List<String> muteCommandBlacklist = new ArrayList<>(List.of(
            "me", "say", "tell", "msg", "w", "whisper", "r", "reply", "mail"));

    @Comment("On a proxy, whether server scopes are checked when a player switches servers.")
    private boolean enforceServerSwitch = true;

    @Comment("How long a join or server switch may wait for the ban check, at most 30s.\n"
            + "- If the check takes longer or fails, the player is turned away.")
    private Duration loginCheckTimeout = Duration.ofSeconds(5);

    @Comment("Kick reasons that leave no record, like /kick --no-record.\n"
            + "- A reason matches when it contains one of these texts, in any case. [] records every kick.")
    private List<String> kickIgnoredReasons = new ArrayList<>(List.of("restarting", "afk"));

    @Comment("On a proxy, servers a banned player may still join: a lobby, limbo or appeal server.\n"
            + "- A player banned while online is sent to the first of these that connects.\n"
            + "- Mutes still apply there. Ignored on a backend (see login-check).")
    private List<String> serversWithoutLoginCheck = new ArrayList<>();

    @Comment("On a backend, false lets banned players join this server (a lobby or limbo behind a proxy).\n"
            + "- Mutes still apply. Ignored on a proxy.")
    private boolean loginCheck = true;

    @Comment("On a backend behind a proxy, whether a ban disconnects an online player from the network.\n"
            + "- Asks the proxy through the BungeeCord plugin channel. On Velocity, this needs\n"
            + "  bungee-plugin-message-channel = true.\n"
            + "- false kicks them from this server only. Bans only: /kick always kicks from this server.")
    private boolean networkKick;

    @Comment("After how long a ban of a player and an address bans the player only: a duration, or never.\n"
            + "- The ban's age decides, so a change applies at once to existing bans too.")
    private String ipBanDecay = "never";

    @Comment("Whether /unban and /unmute of a player also lift the address punishments on every\n"
            + "address recorded for that player, as --chain does for one command.")
    private boolean chainUnban;
}
