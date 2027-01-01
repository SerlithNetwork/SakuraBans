package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;
import org.spongepowered.configurate.objectmapping.meta.Setting;

import java.util.List;

@Getter
@ConfigSerializable
public final class NotificationsSection {

    @Comment("The shortest time between two \"tried to join\" or \"tried to chat\" notices about one player.\n"
            + "- 0s announces every attempt.")
    private String attemptThrottle = "30s";

    @Comment("Whether punishments and revocations are silent, as with -s, when the command has no flag.\n"
            + "- A flag (-s, -p, --hide, --quiet) wins, then a template's silent setting, then this.")
    private boolean silentByDefault;

    @Comment("The types announced to every player, with their revocations: ban, mute, warn, kick.\n"
            + "- [] turns the announcements off. Staff with the notify permission get the staff notice.")
    @Setting("public")
    private List<String> publicTypes = List.of("ban", "mute", "warn", "kick");

    @Comment("Whether players here are told of punishments issued on other servers of the network.")
    private boolean networkBroadcasts = true;

    @Comment("Whether staff notices travel between servers: those of punishments issued elsewhere are\n"
            + "shown here, and the attempt and alt notices of this server are sent to the others.")
    private boolean networkStaffNotices = true;

}
