package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;
import org.spongepowered.configurate.objectmapping.meta.Setting;

import java.util.Map;

@Getter
@ConfigSerializable
public final class ReasonsSection {

    @Comment("The reason used when none is given, at most 2048 characters.")
    @Setting("default")
    private String defaultReason = "No reason specified";

    @Comment("Which punishments need a reason.")
    private RequireSection require = new RequireSection();

    @Comment("Whether reasons may contain line breaks.")
    private boolean allowNewlines;

    @Comment("Reasons that -t <name> fills in: a name and its reason.\n"
            + "- A reason given with -r is added after it. A template with the same name wins.")
    private Map<String, String> shortcuts = Map.of();

    @Getter
    @ConfigSerializable
    public static final class RequireSection {
        private boolean ban;
        private boolean mute;
        private boolean warn;
        private boolean kick;

        @Comment("Revocations: /unban, /unmute and /unwarn.")
        private boolean revoke;
    }
}
