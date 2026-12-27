package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

import java.time.Duration;

@Getter
@ConfigSerializable
public final class PlaceholdersSection {

    @Comment("How often each server reads the network's punishment counts again, at least 30s.\n"
            + "- For the <total_*> and <active_*> tags and placeholders, empty until the first read.")
    private Duration refresh = Duration.ofMinutes(2);
}
