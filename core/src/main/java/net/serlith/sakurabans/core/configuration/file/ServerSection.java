package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;

import java.util.ArrayList;
import java.util.List;

@Getter
@ConfigSerializable
public final class ServerSection {

    private String name = "";
    private List<String> categories = new ArrayList<>();
}
