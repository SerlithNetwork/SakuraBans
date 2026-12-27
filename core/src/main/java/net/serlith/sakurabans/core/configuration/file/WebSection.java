package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

@Getter
@ConfigSerializable
public final class WebSection {

    @Comment("The address of the editor site. Empty turns the editor off.\n"
            + "- https://, or http:// for a loopback or private address.")
    private String url = "https://sakura.serlith.net";

    @Comment("The upload token, if the editor site asks for one. Keep it secret.")
    private String token = "";

    @Comment("Whether a save in the editor applies by itself while its tab stays open.\n"
            + "- false: every save needs /sb applyedits <code>.")
    private boolean liveApply = true;
}
