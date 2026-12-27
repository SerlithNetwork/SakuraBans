package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

import java.util.ArrayList;
import java.util.List;

@Getter
@ConfigSerializable
public final class GeoIpSection {

    @Comment("Whether this server looks up countries in geoip/GeoLite2-Country.mmdb. Needs a restart.\n"
            + "- Lookups use the local file, so no address leaves the server.")
    private boolean enabled;

    @Comment("Your MaxMind account ID and license key (a free GeoLite account) for downloads.\n"
            + "- Keep both secret. Leave both empty to place the file yourself.")
    private String accountId = "";

    private String licenseKey = "";

    @Comment("How often MaxMind is asked for a newer database: at least 1d, or never.\n"
            + "- never only downloads a database when there is none.")
    private String refresh = "7d";

    @Comment("Countries whose players can't join, as ISO 3166-1 alpha-2 codes, for example [CN, RU].\n"
            + "- Players and addresses on the allow list (/sb allow add) still get in.")
    private List<String> blacklist = new ArrayList<>();

    @Comment("When not empty, only players from these countries can join, and the blacklist is ignored.")
    private List<String> whitelist = new ArrayList<>();

    @Comment("Whether a player whose country isn't known may join while a list is set.\n"
            + "- Unknown: a local or private address, an address the database lacks, or no database yet.")
    private boolean allowUnknown = true;
}
