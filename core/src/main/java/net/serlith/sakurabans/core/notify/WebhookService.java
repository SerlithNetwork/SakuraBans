package net.serlith.sakurabans.core.notify;

import com.google.gson.*;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.serlith.sakurabans.api.event.*;
import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.model.Visibility;
import net.serlith.sakurabans.api.punish.PunishmentEdit;
import net.serlith.sakurabans.core.concurrent.SakuraExecutors;
import net.serlith.sakurabans.core.configuration.ConfigService;
import net.serlith.sakurabans.core.configuration.settings.WebhookSettings;
import net.serlith.sakurabans.core.event.SakuraAltsJoinedEvent;
import net.serlith.sakurabans.core.event.SakuraEventBus;
import net.serlith.sakurabans.core.message.Formats;
import net.serlith.sakurabans.core.message.MessageService;
import net.serlith.sakurabans.core.message.Placeholders;
import net.serlith.sakurabans.core.model.ActorSources;
import net.serlith.sakurabans.core.player.NameCache;
import net.serlith.sakurabans.core.punish.ConsoleActions;
import net.serlith.sakurabans.core.scope.SakuraScopeService;
import net.serlith.sakurabans.core.util.Futures;
import net.serlith.sakurabans.core.util.Strings;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

public final class WebhookService {

    static final int ATTEMPTS = 4;
    private static final Duration FIRST_BACKOFF = Duration.ofSeconds(1);
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private final SakuraEventBus events;
    private final ConfigService config;
    private final MessageService messages;
    private final Placeholders placeholders;
    private final Formats formats;
    private final SakuraScopeService scopes;
    private final NameCache names;
    private final SakuraExecutors executors;
    private final InstantSource clock;
    private final ComponentLogger logger;
    private final List<Subscription> subscriptions = new ArrayList<>();
    private final Map<URI, CompletableFuture<Void>> queues = new ConcurrentHashMap<>();
    private final AtomicReference<@Nullable HttpClient> client = new AtomicReference<>();

    public WebhookService(final SakuraEventBus events, final ConfigService config,
            final MessageService messages, final Placeholders placeholders,
            final Formats formats, final SakuraScopeService scopes, final NameCache names,
            final SakuraExecutors executors, final InstantSource clock,
            final ComponentLogger logger) {
        this.events = events;
        this.config = config;
        this.messages = messages;
        this.placeholders = placeholders;
        this.formats = formats;
        this.scopes = scopes;
        this.names = names;
        this.executors = executors;
        this.clock = clock;
        this.logger = logger;
    }

    public void start() {
        this.client.set(HttpClient.newBuilder()
                .connectTimeout(TIMEOUT)
                .executor(this.executors.worker())
                .build());
        this.subscriptions.add(this.events.subscribe(PunishmentCreatedEvent.class,
                EventPriority.MONITOR, event -> {
                    if (!ActorSources.AUTO.equals(event.punishment().source())) {
                        this.punishment(event.punishment().type().name(), event.punishment(),
                                event.visibility(), Map.of());
                    }
                }));
        this.subscriptions.add(this.events.subscribe(PunishmentRevokedEvent.class,
                EventPriority.MONITOR, event -> this.punishment(
                        "UN" + event.punishment().type().name(), event.punishment(),
                        event.visibility(), Map.of())));
        this.subscriptions.add(this.events.subscribe(PunishmentVoidedEvent.class,
                EventPriority.MONITOR, event -> this.punishment("void", event.punishment(),
                        Visibility.NORMAL, Map.of())));
        this.subscriptions.add(this.events.subscribe(PunishmentExpungedEvent.class,
                EventPriority.MONITOR, event -> this.punishment("delete", event.punishment(),
                        Visibility.NORMAL, Map.of())));
        this.subscriptions.add(this.events.subscribe(PunishmentEditedEvent.class,
                EventPriority.MONITOR, event -> this.punishment("edit", event.punishment(),
                        Visibility.NORMAL, Map.of("edit", this.describe(event.edit())))));
        this.subscriptions.add(this.events.subscribe(PunishmentsRolledBackEvent.class,
                EventPriority.MONITOR, this::rolledBack));
        this.subscriptions.add(this.events.subscribe(SakuraAltsJoinedEvent.class,
                EventPriority.MONITOR, this::altsJoined));
    }

    public void stop() {
        this.subscriptions.forEach(Subscription::unsubscribe);
        this.subscriptions.clear();
        final HttpClient current = this.client.getAndSet(null);
        if (current != null) {
            current.close();
        }
    }

    /**
     * {@code visibility}: how the command behind the event is announced. A void, a delete and
     * an edit have none and are always posted, however the punishment itself was announced.
     */
    private void punishment(final String event, final Punishment punishment,
            final Visibility visibility, final Map<String, String> extra) {
        final WebhookSettings settings = this.config.webhooks();
        if (visibility == Visibility.HIDDEN || visibility == Visibility.QUIET) {
            return;
        }
        // The variants: anything but a player is an address; an expiry makes it temporary.
        final boolean address = !(punishment.victim() instanceof PlayerVictim);
        final boolean temporary = punishment.expiresAt().isPresent();
        final Optional<WebhookSettings.Route> found = settings.route(
                event.toLowerCase(Locale.ROOT), visibility == Visibility.SILENT, address,
                temporary);
        found.ifPresent(route -> {
            final Map<String, String> values = this.values(punishment);
            values.putAll(extra);
            this.send(settings, route, values);
        });
    }

    private void rolledBack(final PunishmentsRolledBackEvent event) {
        final WebhookSettings settings = this.config.webhooks();
        settings.route("rollback").ifPresent(route -> {
            final Locale locale = this.messages.defaultLocale();
            final Map<String, String> values = new HashMap<>();
            values.put("victim", this.placeholders.operator(event.request().target(), locale));
            values.put("revoker", this.placeholders.operator(event.request().actor().operator(),
                    locale));
            values.put("revoke_reason", event.request().reason().orElse(""));
            values.put("count", Integer.toString(event.punishments().size()));
            this.send(settings, route, values);
        });
    }

    private void altsJoined(final SakuraAltsJoinedEvent event) {
        final WebhookSettings settings = this.config.webhooks();
        settings.route("alts").ifPresent(route -> {
            final Map<String, String> values = new HashMap<>();
            values.put("victim", event.name());
            values.put("uuid", event.uuid().toString());
            values.put("alts", String.join(", ", event.alts()));
            values.put("count", Integer.toString(event.count()));
            this.send(settings, route, values);
        });
    }

    private Map<String, String> values(final Punishment punishment) {
        final Locale locale = this.messages.defaultLocale();
        final Map<String, String> values =
                new HashMap<>(ConsoleActions.values(punishment, this.names::name));
        values.put("display_id", punishment.displayId());
        values.put("duration", this.formats.length(punishment, locale));
        values.put("expires", this.formats.expiry(punishment, locale));
        values.put("type", this.messages.renderPlain(Placeholders.typeKey(punishment.type()),
                locale));
        values.put("scope", this.scopes.format(punishment.scope()));
        values.put("server", punishment.originServer().orElse(""));
        values.put("revoker", punishment.end().flatMap(end -> end.actor())
                .map(actor -> this.placeholders.operator(actor.operator(), locale))
                .orElse(""));
        values.put("revoke_reason", punishment.end().flatMap(end -> end.reason())
                .or(() -> punishment.voiding().flatMap(voiding -> voiding.reason()))
                .orElse(""));
        if (punishment.type() == PunishmentType.KICK) {
            values.put("duration", "");
        }
        return values;
    }

    private String describe(final PunishmentEdit edit) {
        final Locale locale = this.messages.defaultLocale();
        return switch (edit) {
            case PunishmentEdit.NewReason reason -> "reason: " + reason.reason();
            case PunishmentEdit.NewExpiry expiry -> "expires: " + expiry.expiresAt()
                    .map(at -> this.formats.instant(at, locale)).orElse("never");
            case PunishmentEdit.NewScope scope -> "scope: " + this.scopes.format(scope.scope());
        };
    }

    private void send(final WebhookSettings settings, final WebhookSettings.Route route,
            final Map<String, String> values) {
        final URI url = settings.urlOf(route);
        final String body = payload(settings, route, values, this.clock.instant());
        // One queue per webhook: its messages go out in order, one at a time.
        this.queues.compute(url, (key, previous) -> (previous == null
                ? CompletableFuture.<Void>completedFuture(null) : previous)
                .thenCompose(ignored -> Futures.logged(this.attempt(url, body, 1),
                        this.logger, "post to the webhook on " + url.getHost())
                        .exceptionally(failure -> null)));
    }

    private CompletableFuture<Void> attempt(final URI url, final String body, final int attempt) {
        final HttpClient http = this.client.get();
        if (http == null) {
            return CompletableFuture.completedFuture(null);
        }
        final HttpRequest request = HttpRequest.newBuilder(url)
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .header("User-Agent", "SakuraBans")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .handle((response, failure) -> {
                    if (failure == null && response.statusCode() / 100 == 2) {
                        return CompletableFuture.<Void>completedFuture(null);
                    }
                    if (failure == null && response.statusCode() == 429) {
                        return this.later(retryAfter(response), url, body, attempt);
                    }
                    if (failure == null && response.statusCode() / 100 == 4) {
                        this.logger.warn("The webhook on {} refused a message ({}): {}",
                                url.getHost(), response.statusCode(), response.body());
                        return CompletableFuture.<Void>completedFuture(null);
                    }
                    if (attempt >= ATTEMPTS) {
                        this.logger.warn("Gave up posting to the webhook on {} after {}"
                                + " attempts ({})", url.getHost(), ATTEMPTS, failure != null
                                ? Futures.unwrap(failure).toString()
                                : "status " + response.statusCode());
                        return CompletableFuture.<Void>completedFuture(null);
                    }
                    return this.later(FIRST_BACKOFF.multipliedBy(1L << (attempt - 1)), url, body,
                            attempt);
                })
                .thenCompose(next -> next);
    }

    private CompletableFuture<Void> later(final Duration delay, final URI url, final String body,
            final int attempt) {
        final CompletableFuture<Void> done = new CompletableFuture<>();
        this.executors.schedule(delay, () -> this.attempt(url, body, attempt + 1)
                .whenComplete((ignored, failure) -> {
                    if (failure != null) {
                        done.completeExceptionally(failure);
                    } else {
                        done.complete(null);
                    }
                }));
        return done;
    }

    static Duration retryAfter(final HttpResponse<String> response) {
        final String seconds = response.headers().firstValue("Retry-After")
                .orElseGet(() -> retryAfterInBody(response.body()));
        try {
            final double value = Double.parseDouble(seconds);
            return Duration.ofMillis(Math.max(0L, Math.min(60_000L, (long) (value * 1000))));
        } catch (final NumberFormatException e) {
            return FIRST_BACKOFF;
        }
    }

    private static String retryAfterInBody(final String body) {
        try {
            final JsonElement json = JsonParser.parseString(body);
            if (json.isJsonObject() && json.getAsJsonObject().get("retry_after")
                    instanceof JsonPrimitive value && value.isNumber()) {
                return value.getAsString();
            }
        } catch (final JsonParseException e) {
            // Not JSON.
        }
        return "1";
    }

    static String payload(final WebhookSettings settings, final WebhookSettings.Route route,
            final Map<String, String> values, final Instant at) {
        final JsonArray fields = new JsonArray();
        for (final WebhookSettings.Field field : route.fields()) {
            final String value = fill(field.value(), values);
            if (fields.size() == 25 || value.isBlank()) {
                continue;
            }
            final JsonObject entry = new JsonObject();
            entry.addProperty("name", cut(field.name(), 256));
            entry.addProperty("value", cut(value, 1024));
            entry.addProperty("inline", true);
            fields.add(entry);
        }
        final JsonObject embed = new JsonObject();
        embed.addProperty("title", cut(fill(route.title(), values), 256));
        embed.addProperty("description", cut(fill(route.description(), values), 4096));
        embed.addProperty("color", route.color());
        embed.addProperty("timestamp", at.toString());
        thumbnail(fill(route.thumbnailUrl(), values)).ifPresent(url -> {
            final JsonObject thumbnail = new JsonObject();
            thumbnail.addProperty("url", url);
            embed.add("thumbnail", thumbnail);
        });
        embed.add("fields", fields);
        final JsonArray embeds = new JsonArray();
        embeds.add(embed);
        final JsonObject json = new JsonObject();
        json.addProperty("username", cut(settings.username(), 80));
        if (settings.avatarUrl() != null) {
            json.addProperty("avatar_url", cut(settings.avatarUrl().toString(), 2048));
        }
        final String content = fill(route.content(), values);
        if (!content.isBlank()) {
            json.addProperty("content", cut(content, 2000));
        }
        json.add("embeds", embeds);
        return GSON.toJson(json);
    }

    /** The filled thumbnail URL when it is one Discord takes; a placeholder may leave it broken. */
    private static Optional<String> thumbnail(final String filled) {
        final String url = filled.strip();
        if (url.isEmpty() || url.length() > 2048 || url.chars().anyMatch(Character::isWhitespace)) {
            return Optional.empty();
        }
        try {
            final URI parsed = new URI(url);
            return parsed.getHost() != null && ("https".equals(parsed.getScheme())
                    || "http".equals(parsed.getScheme())) ? Optional.of(url) : Optional.empty();
        } catch (final URISyntaxException e) {
            return Optional.empty();
        }
    }

    private static String fill(final String text, final Map<String, String> values) {
        return ConsoleActions.fill(text, values);
    }

    static String cut(final String text, final int limit) {
        return text.length() > limit ? Strings.truncate(text, limit - 1) + "…" : text;
    }

}
