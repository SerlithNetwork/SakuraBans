package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Getter
@ConfigSerializable
public final class CommandsSection {

    @Comment("The labels of each command: the first is its name, the rest are aliases. Needs a restart.\n"
            + "- A command left out keeps its own name. An empty list ([]) disables it.\n"
            + "- The /sb subcommands follow the sakurabans labels.")
    private Map<String, List<String>> labels = defaultLabels();

    @Comment("Commands only the console (RCON included) may run, whatever permissions a player has.\n"
            + "- The names are those of labels, not the aliases. sakurabans covers every /sb subcommand.")
    private List<String> consoleOnly = new ArrayList<>(List.of("iphistory"));

    @Comment("Whether tab completion offers the names of players who are offline, to those with\n"
            + "sakurabans.suggest.offline. The most recently seen players are offered.")
    private boolean suggestOfflinePlayers = true;

    private static Map<String, List<String>> defaultLabels() {
        final Map<String, List<String>> labels = new LinkedHashMap<>();
        labels.put("sakurabans", List.of("sakurabans", "sb"));
        labels.put("alts", List.of("alts", "dupeip"));
        labels.put("warns", List.of("warns", "warnings"));
        return labels;
    }
}
