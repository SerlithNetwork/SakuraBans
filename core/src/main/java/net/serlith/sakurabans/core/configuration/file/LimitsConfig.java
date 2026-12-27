package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

import java.util.LinkedHashMap;
import java.util.Map;

@Getter
@ConfigSerializable
public final class LimitsConfig {

    @Comment("Over a group's max-duration: true shortens the punishment to it, false refuses it.")
    private boolean reduceToLimit = true;

    @Comment("How long the console waits before punishing the same player with the same type again.\n"
            + "- Guards against double punishments, such as a script that runs twice. 0 for none.")
    private String consoleCooldown = "1s";

    @Comment("Staff groups. The first group, in file order, whose permission staff have applies to them.\n"
            + "- Staff in no group have no limits. The console and plugins only have console-cooldown.\n"
            + "- max-duration and cooldown take a duration per type. A max-duration of permanent, or none\n"
            + "  for a type, means no limit.\n"
            + "- cooldown-redo (default 1s): the wait before punishing a player again after lifting your\n"
            + "  own punishment of them. require-template: true makes punishments need -t or a ladder.\n"
            + "- Example: helper:\n"
            + "    permission: sakurabans.group.helper\n"
            + "    max-duration: {ban: 3d, mute: 1d}\n"
            + "    cooldown: {ban: 30s, kick: 10s}")
    private Map<String, GroupSection> groups = new LinkedHashMap<>();

    @Getter
    @ConfigSerializable
    public static final class GroupSection {

        private String permission = "";
        private Map<String, String> maxDuration = new LinkedHashMap<>();
        private Map<String, String> cooldown = new LinkedHashMap<>();
        private boolean requireTemplate;
        private String cooldownRedo = "1s";
    }
}
