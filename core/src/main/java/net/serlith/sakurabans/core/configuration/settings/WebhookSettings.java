package net.serlith.sakurabans.core.configuration.settings;

import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public record WebhookSettings(boolean enabled, @Nullable URI url, String username,
        @Nullable URI avatarUrl, boolean includeSilent, Map<String, Route> routes) {

    public static final Set<String> EVENTS = Set.of("ban", "mute", "warn", "kick", "unban",
            "unmute", "unwarn", "void", "delete", "edit", "rollback", "alts");

    public static final String SILENT = "silent";
    public static final String ADDRESS = "ip";
    public static final String TEMPORARY = "temporary";

    /**
     * The optional routes of an event, {@code <event>-<variant>}, in the order they are tried:
     * made with {@code -s}, on an address, with an expiry.
     */
    public static final Map<String, List<String>> VARIANTS = Map.of(
            "ban", List.of(SILENT, ADDRESS, TEMPORARY),
            "mute", List.of(SILENT, ADDRESS, TEMPORARY),
            "warn", List.of(SILENT),
            "kick", List.of(SILENT),
            "unban", List.of(SILENT, ADDRESS),
            "unmute", List.of(SILENT, ADDRESS),
            "unwarn", List.of(SILENT));

    /** Every route name: the events and their variants. */
    public static final Set<String> ROUTES = routeNames();

    public WebhookSettings {
        routes = Map.copyOf(routes);
    }

    public Optional<Route> route(final String event) {
        final Route route = this.routes.get(event);
        if (!this.enabled || route == null || !route.enabled()) {
            return Optional.empty();
        }
        return Optional.of(route);
    }

    /**
     * The route of an event for what happened: the first of its variants that applies and has
     * a route, else the event's own. A variant's route that is disabled posts nothing.
     * Something silent is posted only with {@code include-silent}, whatever routes there are.
     */
    public Optional<Route> route(final String event, final boolean silent,
            final boolean address, final boolean temporary) {
        if (!this.enabled || silent && !this.includeSilent) {
            return Optional.empty();
        }
        final Map<String, Boolean> applies = Map.of(SILENT, silent, ADDRESS, address,
                TEMPORARY, temporary);
        for (final String variant : VARIANTS.getOrDefault(event, List.of())) {
            final Route own = this.routes.get(event + "-" + variant);
            if (applies.get(variant) && own != null) {
                return own.enabled() ? Optional.of(own) : Optional.empty();
            }
        }
        return this.route(event);
    }

    /** The event a variant's route belongs to; empty for an event's own route. */
    public static Optional<String> eventOf(final String route) {
        final int dash = route.lastIndexOf('-');
        if (dash < 0) {
            return Optional.empty();
        }
        final String event = route.substring(0, dash);
        return VARIANTS.getOrDefault(event, List.of()).contains(route.substring(dash + 1))
                ? Optional.of(event) : Optional.empty();
    }

    private static Set<String> routeNames() {
        final Set<String> routes = new HashSet<>(EVENTS);
        VARIANTS.forEach((event, variants) -> variants.forEach(
                variant -> routes.add(event + "-" + variant)));
        return Set.copyOf(routes);
    }

    public URI urlOf(final Route route) {
        final URI target = route.url() != null ? route.url() : this.url;
        if (target == null) {
            throw new IllegalStateException("an enabled route without a URL");
        }
        return target;
    }

    /**
     * {@code content}: text above the embed, empty for none. {@code thumbnailUrl}: the embed's
     * small image, empty for none. Both take placeholders, so the URL is checked when filled.
     */
    public record Route(boolean enabled, @Nullable URI url, String content, String title,
            int color, String description, String thumbnailUrl, List<Field> fields) {

        public Route {
            fields = List.copyOf(fields);
        }
    }

    public record Field(String name, String value) {
    }

}
