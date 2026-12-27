package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

import java.util.ArrayList;
import java.util.List;

@Getter
@ConfigSerializable
public final class ServerSection {

    @Comment("This server's name, used for server scopes and staff notices.\n"
            + "- 1-64 characters of a-z, 0-9, _ and -. Empty for none.\n"
            + "- On a backend, use the name the proxy knows the server by (in velocity.toml).")
    private String name = "";

    @Comment("Categories this backend belongs to, so category:<name> punishments apply here.")
    private List<String> categories = new ArrayList<>();
}
