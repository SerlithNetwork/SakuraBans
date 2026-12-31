package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import net.serlith.sakurabans.core.configuration.settings.ExemptionProvider;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

import java.util.ArrayList;
import java.util.List;

@Getter
@ConfigSerializable
public final class ExemptionSection {

    @Comment("Who can't be punished:\n"
            + "- NONE: nobody is exempt.\n"
            + "- PERMISSION: players with sakurabans.<type>.exempt.\n"
            + "- LUCKPERMS_WEIGHT: staff can't punish someone with a higher group weight. Needs LuckPerms.")
    private ExemptionProvider provider = ExemptionProvider.PERMISSION;

    @Comment("With LUCKPERMS_WEIGHT, whether staff may punish someone with the same weight.")
    private boolean permitSameWeight = true;

    @Comment("Whether exemption also protects punishments from being edited or revoked by lower staff.")
    private boolean protectsEdits = true;

    @Comment("Whether a punishment issued by the console can only be edited, revoked or replaced by\n"
            + "the console and by staff with sakurabans.console.override.")
    private boolean protectConsolePunishments;

    @Comment("Players who can't be punished, whatever the provider says: a name or a UUID.\n"
            + "- Add :ban, :mute, :warn or :kick to exempt them from that type only (Steve:mute).\n"
            + "- Prefer UUIDs: a name only matches while this server knows the player.")
    private List<String> players = new ArrayList<>();

    @Comment("LuckPerms groups whose members can't be punished.")
    private List<String> groups = new ArrayList<>();
}
