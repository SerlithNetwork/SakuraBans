package net.serlith.sakurabans.core.configuration.file;

import lombok.Getter;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

import java.util.LinkedHashMap;
import java.util.Map;

@Getter
@ConfigSerializable
public final class WebhooksConfig {

    @Comment("Whether webhooks are sent at all.")
    private boolean enabled;

    @Comment("The webhook URL that routes use unless they name their own. Keep it secret.\n"
            + "- In Discord: Server settings > Integrations > Webhooks.")
    private String url = "";

    @Comment("The name the messages show.")
    private String username = "SakuraBans";

    @Comment("The avatar the messages show, as an http(s) URL. Empty uses the webhook's own avatar.")
    private String avatarUrl = "";

    @Comment("Whether punishments and revocations made with -s are posted.\n"
            + "- Those made with --hide or --quiet never are.")
    private boolean includeSilent;

    @Comment("One route per event: ban, mute, warn, kick, unban, unmute, unwarn, void, delete, edit,\n"
            + "rollback and alts.\n"
            + "- An event without a route, or with enabled: false, is not posted.\n"
            + "- A route has enabled, url (empty uses the one above), content, title, color (#rrggbb),\n"
            + "  description, thumbnail-url and fields (up to 25 name: text pairs; a field whose text is\n"
            + "  empty is left out).\n"
            + "- Optional routes: <event>-silent, <event>-ip, <event>-temporary.\n"
            + "- Placeholders: {victim} {uuid} {address} {id} {display_id} {operator} {reason} {duration}\n"
            + "  {expires} {type} {scope} {server} {revoker} {revoke_reason} {edit} {count} {alts}")
    private Map<String, RouteSection> routes = defaultRoutes();

    @Getter
    @ConfigSerializable
    public static final class RouteSection {

        private boolean enabled = true;
        private String url = "";
        private String content = "";
        private String title = "";
        private String color = "#95a5a6";
        private String description = "";
        private String thumbnailUrl = "";
        private Map<String, String> fields = new LinkedHashMap<>();
    }

    private static Map<String, RouteSection> defaultRoutes() {
        final Map<String, RouteSection> routes = new LinkedHashMap<>();
        routes.put("ban", route("Ban", "#e74c3c",
                "{victim} was banned by {operator}",
                "Reason", "{reason}",
                "Duration", "{duration}",
                "Scope", "{scope}",
                "Id", "#{display_id}"));
        routes.put("mute", route("Mute", "#e67e22",
                "{victim} was muted by {operator}",
                "Reason", "{reason}",
                "Duration", "{duration}",
                "Scope", "{scope}",
                "Id", "#{display_id}"));
        routes.put("warn", route("Warning", "#f1c40f",
                "{victim} was warned by {operator}",
                "Reason", "{reason}",
                "Id", "#{display_id}"));
        routes.put("kick", route("Kick", "#f39c12",
                "{victim} was kicked by {operator}",
                "Reason", "{reason}"));
        routes.put("unban", route("Unban", "#2ecc71",
                "{victim} was unbanned by {revoker}",
                "Reason", "{revoke_reason}",
                "Id", "#{display_id}"));
        routes.put("unmute", route("Unmute", "#2ecc71",
                "{victim} was unmuted by {revoker}",
                "Reason", "{revoke_reason}",
                "Id", "#{display_id}"));
        routes.put("unwarn", route("Warning removed", "#2ecc71",
                "A warning of {victim} was removed by {revoker}",
                "Id", "#{display_id}"));
        routes.put("void", route("Voided", "#95a5a6",
                "The {type} of {victim} was voided by {revoker}",
                "Reason", "{revoke_reason}",
                "Id", "#{display_id}"));
        routes.put("delete", route("Deleted", "#7f8c8d",
                "The {type} of {victim} was deleted",
                "Id", "#{display_id}"));
        routes.put("edit", route("Changed", "#3498db",
                "The {type} of {victim} was changed: {edit}",
                "Id", "#{display_id}"));
        routes.put("rollback", route("Staff rollback", "#9b59b6",
                "{count} punishments by {victim} were lifted by {revoker}",
                "Reason", "{revoke_reason}"));
        final RouteSection alts = route("Alts", "#1abc9c",
                "{victim} joined with {count} alts",
                "Alts", "{alts}");
        alts.enabled = false;
        routes.put("alts", alts);
        return routes;
    }

    private static RouteSection route(final String title, final String color,
            final String description, final String... fields) {
        final RouteSection route = new RouteSection();
        route.title = title;
        route.color = color;
        route.description = description;
        for (int i = 0; i < fields.length; i += 2) {
            route.fields.put(fields[i], fields[i + 1]);
        }
        return route;
    }
}
