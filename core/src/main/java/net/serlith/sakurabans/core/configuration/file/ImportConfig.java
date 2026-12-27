package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

@Getter
@ConfigSerializable
public final class ImportConfig {

    @Comment("Another SakuraBans database, to move everything to this one, for example from H2 to MariaDB.\n"
            + "- Only into an empty database, from the same SakuraBans version.\n"
            + "- In every section, an empty jdbc-url disables the source. A jdbc-url starts with\n"
            + "  jdbc:mariadb://, jdbc:mysql://, jdbc:postgresql://, jdbc:h2: or jdbc:hsqldb:file:.")
    private DatabaseSection self = database("", "sakurabans", "", "sb_");

    @Comment("LibertyBans. The default is its HSQLDB file. With a database server, use its connection.")
    private DatabaseSection libertybans = database("jdbc:hsqldb:file:plugins/LibertyBans/internal"
            + "/hypersql/punishments-database;hsqldb.lock_file=false", "SA", "", "libertybans_");

    @Comment("LiteBans. The H2 1.x file of older LiteBans versions can't be opened: move to MySQL first.")
    private DatabaseSection litebans = database("jdbc:h2:./plugins/LiteBans/litebans", "", "",
            "litebans_");

    @Comment("AdvancedBan. The default is its HSQLDB file. With MySQL, use AdvancedBan's connection.")
    private DatabaseSection advancedban = database(
            "jdbc:hsqldb:file:plugins/AdvancedBan/data/storage;hsqldb.lock_file=false", "SA", "",
            "");

    @Comment("BanManager. The default is its H2 file. With MariaDB or MySQL, use BanManager's connection.")
    private DatabaseSection banmanager = database("jdbc:h2:./plugins/BanManager/local-bans", "",
            "", "bm_");

    @Comment("The server's own ban lists (/ban and /ban-ip), as JSON files.")
    private VanillaSection vanilla = new VanillaSection();

    @Getter
    @ConfigSerializable
    public static final class DatabaseSection {
        private String jdbcUrl = "";
        private String username = "";
        private String password = "";
        private String tablePrefix = "";

        // The password must never reach a log.
        @Override
        public String toString() {
            return "DatabaseSection[jdbcUrl=" + this.jdbcUrl + ", username=" + this.username
                    + ", password=***, tablePrefix=" + this.tablePrefix + "]";
        }
    }

    @Getter
    @ConfigSerializable
    public static final class VanillaSection {
        private String bannedPlayers = "banned-players.json";
        private String bannedIps = "banned-ips.json";
    }

    private static DatabaseSection database(final String jdbcUrl, final String username,
            final String password, final String tablePrefix) {
        final DatabaseSection section = new DatabaseSection();
        section.jdbcUrl = jdbcUrl;
        section.username = username;
        section.password = password;
        section.tablePrefix = tablePrefix;
        return section;
    }
}
