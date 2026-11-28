package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;

import java.time.Duration;

@Getter
@ConfigSerializable
public final class PlaceholdersSection {

    private Duration refresh = Duration.ofMinutes(2);
}
