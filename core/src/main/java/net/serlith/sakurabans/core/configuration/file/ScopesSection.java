package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;
import org.spongepowered.configurate.objectmapping.meta.Setting;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Getter
@ConfigSerializable
public final class ScopesSection {

    @Comment("Where a punishment applies when the command names no scope:\n"
            + "- global, local, server:<name> or category:<name>.\n"
            + "- local is this server, or on a proxy the server the staff member is on.")
    @Setting("default")
    private String defaultScope = "global";

    @Comment("Whether staff need the sakurabans.scope.* permissions to punish or revoke in a scope.")
    private boolean requirePermissions;

    @Comment("Categories of servers, for category:<name> punishments: a name and its list of servers.\n"
            + "- Keep it the same on every backend.\n"
            + "- Example: minigames: [bedwars-1, bedwars-2, skywars]")
    private Map<String, List<String>> categories = new LinkedHashMap<>();
}
