package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Setting;

import java.util.List;

@Getter
@ConfigSerializable
public final class NotificationsSection {

    private String attemptThrottle = "30s";
    private boolean silentByDefault;
    @Setting("public")
    private List<String> publicTypes = List.of("ban", "mute", "warn", "kick");

}
