package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

@Getter
@ConfigSerializable
public final class AuditSection {

    @Comment("How long the entries of /sb audit are kept: a duration such as 365d, or never.")
    private String retention = "never";
}
