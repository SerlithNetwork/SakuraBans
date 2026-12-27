package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

@Getter
@ConfigSerializable
public final class MainConfig {

    private ServerSection server = new ServerSection();
    private ScopesSection scopes = new ScopesSection();

    @Comment("The web editor of /sb editor.")
    private WebSection web = new WebSection();

    private EnforcementSection enforcement = new EnforcementSection();
    private AltsSection alts = new AltsSection();
    private ReasonsSection reasons = new ReasonsSection();
    private ExemptionSection exemption = new ExemptionSection();
    private WarningsSection warnings = new WarningsSection();
    private DisplaySection display = new DisplaySection();
    private LockdownSection lockdown = new LockdownSection();
    private NotificationsSection notifications = new NotificationsSection();
    private PlayersSection players = new PlayersSection();
    private AuditSection audit = new AuditSection();
    private PlaceholdersSection placeholders = new PlaceholdersSection();
    private GeoIpSection geoip = new GeoIpSection();
    private CommandsSection commands = new CommandsSection();
}
