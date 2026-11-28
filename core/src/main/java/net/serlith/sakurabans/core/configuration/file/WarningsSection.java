package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Getter
@ConfigSerializable
public final class WarningsSection {

    private String expireAfter = "30d";
    private Map<String, List<String>> actions = new LinkedHashMap<>();

}
