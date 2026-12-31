package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import net.serlith.sakurabans.core.configuration.settings.AltAutoBan;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

import java.util.ArrayList;
import java.util.List;

@Getter
@ConfigSerializable
public final class AltsSection {

    @Comment("Whether names and addresses are recorded when players join.")
    private boolean registerOnConnection = true;

    @Comment("Servers that never record addresses, such as login or limbo servers behind a proxy.")
    private List<String> serversWithoutIpRegistration = new ArrayList<>(List.of("auth", "limbo"));

    @Comment("How long recorded addresses count for alt detection: a duration, or never.")
    private String recordExpiration = "never";

    private JoinNotificationSection joinNotification = new JoinNotificationSection();

    @Comment("Accounts and addresses that /alts, /ipreport and the join notification never list.\n"
            + "- Names, UUIDs, addresses or ranges (10.0.0.0/8, 10.0.*.*).\n"
            + "- Staff with sakurabans.alts.viewhidden and the console still see them.")
    private List<String> hiddenPlayers = new ArrayList<>();

    @Comment("Automatic alt bans:\n"
            + "- DISABLED: none.\n"
            + "- ON_BAN: a ban of a player also bans the accounts /alts lists for them.\n"
            + "- ON_JOIN: as ON_BAN, and an account an address or composite ban reaches is banned on join.\n"
            + "- ON_JOIN_LINKED: as ON_JOIN, and an account that joins while one of the accounts /alts\n"
            + "  lists for it is banned gets that ban, with every other listed account.\n"
            + "- Does nothing until the console runs /sb accept alts once.\n"
            + "- Revoking the first ban doesn't lift the bans it made. Use /staffrollback for that.")
    private AltAutoBan autoBan = AltAutoBan.DISABLED;

    @Comment("A /ban that would also ban more linked accounts than this needs --confirm (0: always).")
    private int autoBanConfirmAbove = 5;

    @Comment("Whether only the console (RCON included) may use /iphistory.\n"
            + "- false also lets staff with sakurabans.alts.iphistory use it.")
    private boolean iphistoryConsoleOnly = true;

    @Getter
    @ConfigSerializable
    public static final class JoinNotificationSection {
        @Comment("Whether staff with sakurabans.alts.notify are told about a joining player's alts.\n"
                + "- At most once per player every 30 minutes.")
        private boolean enabled = true;

        @Comment("Only when one of the alts has an active punishment.")
        private boolean onlyIfPunished = true;

        @Comment("The fewest alts that trigger a notice.")
        private int threshold = 1;

        @Comment("The most alts listed in one notice, at most 50.")
        private int limit = 20;
    }
}
