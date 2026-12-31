package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

@Getter
@ConfigSerializable
public final class PlayersSection {

    @Comment("Whether a name SakuraBans has never seen is looked up through Mojang.\n"
            + "- Turn it off on shared hosting, where servers on one address share Mojang's rate limit.")
    private boolean remoteLookup = true;

    @Comment("The longest player name commands take, from 16 (Minecraft's own limit) to 32.\n"
            + "- Raise it only if the server lets longer names join.")
    private int maxNameLength = 16;
}
