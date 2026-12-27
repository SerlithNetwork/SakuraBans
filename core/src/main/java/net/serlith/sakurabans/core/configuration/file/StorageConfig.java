package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import net.serlith.sakurabans.core.configuration.settings.StorageType;
import net.serlith.sakurabans.core.configuration.settings.SyncMode;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@Getter
@ConfigSerializable
public final class StorageConfig {

    @Comment("The database:\n"
            + "- H2: a local file (the default).\n"
            + "- MARIADB, MYSQL, POSTGRESQL: a database server. Servers that share one share punishments.")
    private StorageType type = StorageType.H2;

    private H2Section h2 = new H2Section();

    @Comment("The database server's host. Ignored with H2, like port, database, username and password.")
    private String host = "localhost";

    @Comment("0 uses the database's default port: 3306, or 5432 for PostgreSQL.")
    private int port;

    @Comment("The name of the database, which must already exist.")
    private String database = "sakurabans";

    private String username = "sakurabans";
    private String password = "";

    @Comment("Put before every table name: 1-16 characters of a-z, 0-9 and _, starting with a letter.\n"
            + "- Changing it later points SakuraBans at new, empty tables.")
    private String tablePrefix = "sb_";

    @Comment("The PostgreSQL schema. Empty uses public.")
    private String schema = "";

    @Comment("Extra JDBC connection properties of the driver, as name: 'value' pairs (useSSL: 'true').")
    private Map<String, String> properties = new LinkedHashMap<>();

    private PoolSection pool = new PoolSection();
    private SyncSection sync = new SyncSection();

    @Getter
    @ConfigSerializable
    public static final class H2Section {
        @Comment("The H2 file in the plugin's data/ folder, without extension (data/sakurabans.mv.db).")
        private String file = "sakurabans";
    }

    @Getter
    @ConfigSerializable
    public static final class PoolSection {
        @Comment("The most connections open at once.")
        private int maximumSize = 10;

        @Comment("Connections kept open while idle, from 0 up to maximum-size.")
        private int minimumIdle = 2;

        @Comment("How long to wait for a free connection.")
        private Duration connectionTimeout = Duration.ofSeconds(5);

        @Comment("How long a connection is kept before it is replaced.\n"
                + "- Keep it shorter than the database's own connection time limit.")
        private Duration maxLifetime = Duration.ofMinutes(30);
    }

    @Getter
    @ConfigSerializable
    public static final class SyncSection {
        @Comment("How servers on one database tell each other about punishments:\n"
                + "- NONE: a mute from another server arrives within about a minute, a ban at the next join.\n"
                + "- SQL: polls a table, for networks. Needs MARIADB, MYSQL or POSTGRESQL.")
        private SyncMode mode = SyncMode.NONE;

        @Comment("How often SQL sync checks for news, from 250ms to 30s.\n"
                + "- Expiry uses each server's own clock, so keep every server on NTP.")
        private Duration pollInterval = Duration.ofSeconds(2);
    }
}
