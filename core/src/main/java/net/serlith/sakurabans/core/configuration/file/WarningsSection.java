package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import net.serlith.sakurabans.core.configuration.settings.ActionRunner;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Getter
@ConfigSerializable
public final class WarningsSection {

    @Comment("How long a warning stays active: a duration, or never.")
    private String expireAfter = "30d";

    @Comment("Console commands run when a player reaches a number of active warnings, in every scope.\n"
            + "- The key is the number of warnings. Its commands run when the count is exactly that.\n"
            + "- Placeholders: {victim} {uuid} {address} {id} {operator} {reason} {duration} {count}.\n"
            + "- Quote the commands, because YAML reads {...} as a section.\n"
            + "- Example: 3: [\"tempmute {victim} 1h -r Three active warnings\"]")
    private Map<String, List<String>> actions = new LinkedHashMap<>();

    @Comment("Who runs those commands: CONSOLE or OPERATOR.")
    private ActionRunner actionsRunAs = ActionRunner.CONSOLE;

    @Comment("Whether the counted warnings end once their commands ran.")
    private boolean deleteAfterAction = false;

}
