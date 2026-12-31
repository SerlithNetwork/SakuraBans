package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import net.serlith.sakurabans.core.configuration.settings.IdStyle;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

@Getter
@ConfigSerializable
public final class DisplaySection {

    @Comment("The language for messages when the player's own isn't known, such as on ban screens.")
    private String defaultLocale = "en_US";

    @Comment("How dates are shown, as a java.time pattern.")
    private String dateFormat = "dd MMM yyyy HH:mm";

    @Comment("The time zone for dates: default (the server's), or a zone such as UTC or Europe/Berlin.")
    private String timezone = "default";

    @Comment("How punishment ids are shown:\n"
            + "- NUMERIC: 12\n"
            + "- SCRAMBLED: K7Q2M9XA\n"
            + "- BOTH: 12/K7Q2M9XA")
    private IdStyle idStyle = IdStyle.NUMERIC;

    @Comment("Whether addresses are shown as 203.*.*.* to staff without sakurabans.viewips.")
    private boolean censorIpAddresses = true;

    @Comment("Whether staff notices and broadcasts show a player's display name (a nickname, a prefix)\n"
            + "while the player is on this server. A proxy has no display names.")
    private boolean useDisplayNames = false;
}
