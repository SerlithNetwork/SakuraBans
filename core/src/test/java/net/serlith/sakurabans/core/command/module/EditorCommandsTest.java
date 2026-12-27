package net.serlith.sakurabans.core.command.module;

import com.google.gson.*;
import net.serlith.sakurabans.api.model.CategoryScope;
import net.serlith.sakurabans.api.model.GlobalScope;
import net.serlith.sakurabans.api.model.Scope;
import net.serlith.sakurabans.api.model.ServerScope;
import net.serlith.sakurabans.api.template.TemplateInfo;
import net.serlith.sakurabans.core.RecordingLogger;
import net.serlith.sakurabans.core.TestConfig;
import net.serlith.sakurabans.core.admin.EditorSeal;
import net.serlith.sakurabans.core.admin.FakeEditorSite;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.configuration.TemplateFiles;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.AdminResult;
import net.serlith.sakurabans.core.model.TemplateBuilder;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.util.Scopes;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;

class EditorCommandsTest extends EditorTest {

    private static final Path FIXTURES = Path.of(System.getProperty(
            "sakurabans.protocolFixtures", "../protocol/fixtures"));

    @Override
    protected String configYaml() {
        return super.configYaml() + "alts:\n  join-notification:\n    threshold: 3\n";
    }

    @Test
    void theUploadHoldsTheSectionsTheSenderMayEdit() {
        final JsonObject all = this.open(this.console, "").payload();
        Assertions.assertThat(all.getAsJsonObject("meta").getAsJsonArray("sections"))
                .hasToString("[\"settings\",\"messages\",\"templates\"]");
        Assertions.assertThat(all.getAsJsonObject("meta").get("platform").getAsString())
                .isEqualTo("paper");
        Assertions.assertThat(all.getAsJsonObject("settings").getAsJsonArray("fields").asList())
                .extracting(field -> field.getAsJsonObject().get("key").getAsString())
                .contains("reasons.default", "scopes.categories")
                .doesNotContain("server.name", "web.url", "web.token", "web.live-apply",
                        "commands.labels");
        Assertions.assertThat(all.getAsJsonObject("messages").getAsJsonArray("locales").asList())
                .extracting(locale -> locale.getAsJsonObject().get("locale").getAsString())
                .contains("en_US");
        Assertions.assertThat(this.count(SakuraTables.EDITOR_SESSIONS)).isOne();
        Assertions.assertThat(this.site.requests().getFirst().headers().get("Authorization"))
                .containsExactly("Bearer " + TOKEN);
        this.saidLast(this.console, MessageKey.EDITOR_LIVE);

        final UUID uuid = UUID.randomUUID();
        final FakeCommandActor templater = FakeCommandActor.player(uuid, "Tem",
                Permissions.EDITOR, Permissions.ADMIN_TEMPLATES);
        final JsonObject templates = this.open(templater, "").payload();
        Assertions.assertThat(templates.keySet())
                .containsExactly("format", "meta", "templates", "lookups");
        Assertions.assertThat(templates.getAsJsonObject("meta").getAsJsonObject("uploader")
                .get("uuid").getAsString()).isEqualTo(uuid.toString());

        templater.clear();
        this.run(templater, "sb editor settings");
        this.saidLast(templater, MessageKey.EDITOR_NO_SECTIONS);
        this.run(templater, "sb editor plugins");
        this.saidLast(templater, MessageKey.EDITOR_UNKNOWN_SECTION, "input", "plugins");
        final FakeCommandActor nobody = FakeCommandActor.player(UUID.randomUUID(), "No",
                Permissions.EDITOR);
        this.run(nobody, "sb editor");
        this.saidLast(nobody, MessageKey.EDITOR_NO_SECTIONS);
    }

    @Test
    void eachSectionAppliesAndTheSenderSeesEveryChange() {
        this.templates.create(template("spam", "Spamming"), CONSOLE).join();
        this.templates.create(template("old", "Old"), CONSOLE).join();
        this.settingsService.update(Map.of("enforcement.address-strictness", "STRICT"),
                this.settingsService.version(), CONSOLE).join();
        final Session session = this.open(this.console, "");
        final String longReason = "x".repeat(100);

        final String code = this.save(session,
                """
                {"format": 1,
                 "settings": [{"scope": "global", "expectedVersion": %d,
                              "set": {"reasons.default": "%s",
                                      "alts.join-notification.threshold": 4},
                              "reset": ["enforcement.address-strictness"]}],
                 "messages": [{"scope": "global", "locale": "fr_FR", "expectedVersion": 0,
                               "set": {"chat.muted": "<red>Muet : <reason></red>"}}],
                 "templates": [
                   {"op": "create", "scope": "global", "name": "advertising",
                    "definition": {"type": "mute", "reason": "Ads", "duration": "1d"}},
                   {"op": "update", "scope": "global", "name": "spam", "expectedVersion": %d,
                    "definition": {"type": "mute", "reason": "Spam", "duration": "1d"}},
                   {"op": "delete", "scope": "global", "name": "old", "expectedVersion": %d}]}
                """.formatted(this.settingsService.version(), longReason, this.version("spam"),
                this.version("old")));
        final List<String> lines = this.apply(this.console, code);

        Assertions.assertThat(lines).containsExactly(
                this.settingSet("reasons.default", "global", this.builtIn("reasons.default"),
                        "x".repeat(59) + "…"),
                this.settingSet("alts.join-notification.threshold", "global",
                        this.builtIn("alts.join-notification.threshold"), "4"),
                this.settingReset("enforcement.address-strictness", "global",
                        this.builtIn("enforcement.address-strictness")),
                this.messageSet("chat.muted", "fr_FR", "global", "<red>Muet : <reason></red>"),
                this.created("advertising"),
                this.changed("spam", "global", this.field("reason", "Spamming", "Spam"),
                        this.field("duration")),
                this.deleted("old", "global"),
                this.summary(7, 0, 0));
        Assertions.assertThat(this.config.settings().reasons().defaultReason())
                .isEqualTo(longReason);
        Assertions.assertThat(this.config.settings().enforcement().addressStrictness().name())
                .isEqualTo("NORMAL");
        Assertions.assertThat(this.messages.find("chat.muted", Locale.FRANCE))
                .contains("<red>Muet : <reason></red>");
        Assertions.assertThat(this.templates.find("advertising")).isPresent();
        Assertions.assertThat(this.templates.find("old")).isEmpty();
        Assertions.assertThat(this.templates.find("spam").orElseThrow().template().reason())
                .isEqualTo("Spam");
        final List<String> sources = this.read(dsl -> dsl.selectDistinct(
                SakuraTables.AUDIT_LOG.SOURCE).from(SakuraTables.AUDIT_LOG)
                .fetch(SakuraTables.AUDIT_LOG.SOURCE));
        Assertions.assertThat(sources).contains("web");
        final JsonObject result = this.result(session, code);
        Assertions.assertThat(result.get("by").getAsString()).isEqualTo("command");
        Assertions.assertThat(result.getAsJsonArray("changes").get(0).getAsJsonObject()
                .get("detail").getAsString())
                .isEqualTo(this.builtIn("reasons.default") + " → " + longReason);

        // Another save that changes nothing is unchanged.
        Assertions.assertThat(this.apply(this.console, this.save(session,
                """
                {"format": 1, "settings": [{"scope": "global", "expectedVersion": 99,
                 "set": {"alts.join-notification.threshold": 4}}]}
                """))).containsExactly(
                        this.unchanged("settings", "alts.join-notification.threshold", "global"),
                        this.summary(0, 1, 0));
    }

    @Test
    void playersSeeTheLinesInChatAndConflictsLeaveTheRestApplied() {
        this.templates.create(template("spam", "Spamming"), CONSOLE).join();
        final FakeCommandActor admin = FakeCommandActor.player(MOD, "Mod", Permissions.EDITOR,
                Permissions.ADMIN_TEMPLATES, Permissions.ADMIN_MESSAGES);
        final Session session = this.open(admin, "");
        final long stale = this.version("spam");
        this.templates.update(template("spam", "Changed meanwhile"), stale, CONSOLE).join();

        final String code = this.save(session,
                """
                {"format": 1,
                 "messages": [{"scope": "global", "locale": "en_US", "expectedVersion": 0,
                               "set": {"chat.muted": "<b>Quiet</b> <reason>"}}],
                 "templates": [
                   {"op": "update", "scope": "global", "name": "spam", "expectedVersion": %d,
                    "definition": {"type": "mute", "reason": "Mine", "duration": "1h"}},
                   {"op": "create", "scope": "global", "name": "flood",
                    "definition": {"type": "mute", "reason": "Flood", "duration": "1h"}}]}
                """.formatted(stale));
        final List<String> lines = this.apply(admin, code);

        Assertions.assertThat(lines).containsExactly(
                this.messageSet("chat.muted", "en_US", "global", "<b>Quiet</b> <reason>"),
                this.conflict("templates", "spam", "global"),
                this.created("flood"),
                this.summary(2, 0, 1),
                this.line(MessageKey.EDITOR_APPLY_CONFLICT_HINT));
        Assertions.assertThat(this.templates.find("spam").orElseThrow().template().reason())
                .isEqualTo("Changed meanwhile");
        Assertions.assertThat(this.templates.find("flood")).isPresent();
        // The sender is the creator: told once, in the reply.
        Assertions.assertThat(lines(this.platform.online(MOD).orElseThrow())).isEmpty();
        Assertions.assertThat(this.result(session, code).getAsJsonArray("changes").get(1)
                .getAsJsonObject().get("action").getAsString()).isEqualTo("conflict");
    }

    @Test
    void variantsAreCreatedUpdatedAndDeletedByScopeAndName() {
        this.templates.create(template("spam", "Spamming"), CONSOLE).join();
        this.templates.create(TemplateBuilder.from(template("spam", "Skywars"))
                .variant(ServerScope.of("skywars")).build(), CONSOLE).join();
        this.templates.create(template("old", "Old"), CONSOLE).join();
        this.templates.create(TemplateBuilder.from(template("old", "Old here"))
                .variant(CategoryScope.of("games")).build(), CONSOLE).join();
        final FakeCommandActor admin = FakeCommandActor.player(MOD, "Mod", Permissions.EDITOR,
                Permissions.ADMIN_TEMPLATES);
        final Session session = this.open(admin, "templates");
        Assertions.assertThat(session.payload().getAsJsonObject("templates")
                .getAsJsonArray("items").asList().stream().map(item -> item.getAsJsonObject()
                        .get("scope").getAsString() + " " + item.getAsJsonObject().get("name")
                        .getAsString()).toList()).containsExactly("global old",
                                "category:games old", "global spam", "server:skywars spam");

        // Listed out of order: the variant before its global template, which comes first.
        final String code = this.save(session,
                """
                {"format": 1, "templates": [
                   {"op": "create", "scope": "category:games", "name": "flood",
                    "definition": {"type": "mute", "reason": "Flood here", "duration": "2h"}},
                   {"op": "create", "scope": "global", "name": "flood",
                    "definition": {"type": "mute", "reason": "Flood", "duration": "1h"}},
                   {"op": "update", "scope": "server:skywars", "name": "spam",
                    "expectedVersion": 1,
                    "definition": {"type": "mute", "reason": "Skywars spam"}},
                   {"op": "update", "scope": "server:lobby", "name": "spam",
                    "expectedVersion": 1,
                    "definition": {"type": "mute", "reason": "Nowhere"}},
                   {"op": "create", "scope": "server:lobby", "name": "old",
                    "definition": {"type": "ban", "reason": "Wrong kind"}},
                   {"op": "delete", "scope": "global", "name": "old", "expectedVersion": 1}]}
                """);
        final List<String> lines = this.apply(admin, code);

        Assertions.assertThat(lines).containsExactly(
                this.created("flood"),
                this.created("flood", "category:games"),
                this.changed("spam", "server:skywars",
                        this.field("reason", "Skywars", "Skywars spam")),
                this.conflict("templates", "spam", "server:lobby"),
                this.line(MessageKey.EDITOR_APPLY_FAILED, "section", "templates", "target",
                        "old", "where", this.where("server:lobby"), "details",
                        "type a variant has its global template's type: mute"),
                this.deleted("old", "global"),
                this.deleted("old", "category:games"),
                this.summary(5, 0, 2),
                this.line(MessageKey.EDITOR_APPLY_CONFLICT_HINT));
        Assertions.assertThat(this.templates.find("flood", CategoryScope.of("games"))
                .orElseThrow().template().reason()).isEqualTo("Flood here");
        Assertions.assertThat(this.templates.find("old")).isEmpty();
        Assertions.assertThat(this.templates.variants("old")).isEmpty();
        Assertions.assertThat(this.result(session, code).getAsJsonArray("changes").get(1)
                .getAsJsonObject().get("scope").getAsString()).isEqualTo("category:games");
    }

    @Test
    void theCreatorIsToldWhenSomeoneElseApplies() {
        final UUID uuid = UUID.randomUUID();
        final FakeCommandActor creator = FakeCommandActor.player(uuid, "Alex",
                Permissions.EDITOR, Permissions.ADMIN_TEMPLATES);
        final Session session = this.open(creator, "");
        final FakeOnlinePlayer online = this.platform.online(uuid).orElseThrow();
        this.platform.leave(uuid);
        final String first = this.save(session,
                """
                {"format": 1, "templates": [{"op": "create", "scope": "global", "name": "first",
                  "definition": {"type": "mute", "reason": "One", "duration": "1h"}}]}
                """);

        // Offline: nobody to tell but the console that ran it.
        Assertions.assertThat(this.apply(this.console, first))
                .containsExactly(this.created("first"), this.summary(1, 0, 0));
        Assertions.assertThat(lines(online)).isEmpty();

        final FakeOnlinePlayer back = this.platform.join(uuid, "Alex", this.home);
        final String second = this.save(session,
                """
                {"format": 1, "templates": [{"op": "create", "scope": "global", "name": "second",
                  "definition": {"type": "mute", "reason": "Two", "duration": "1h"}}]}
                """);
        this.apply(this.console, second);
        Assertions.assertThat(lines(back)).containsExactly(
                this.line(MessageKey.EDITOR_APPLIED_BY, "name", "CONSOLE"),
                this.created("second"), this.summary(1, 0, 0));

        // A console creator hears it in the console.
        final Session own = this.open(this.console, "templates");
        final FakeCommandActor other = FakeCommandActor.player(MOD, "Mod", Permissions.EDITOR,
                Permissions.ADMIN_TEMPLATES);
        final int before = this.platform.consoleMessages().size();
        this.apply(other, this.save(own,
                """
                {"format": 1, "templates": [{"op": "delete", "scope": "global", "name": "second",
                  "expectedVersion": 1}]}
                """));
        Assertions.assertThat(this.stripped(this.platform.consoleMessages().subList(before,
                this.platform.consoleMessages().size()).stream().map(EditorTest::plain)
                .toList())).containsExactly(
                        this.line(MessageKey.EDITOR_APPLIED_BY, "name", "Mod"),
                        this.deleted("second", "global"), this.summary(1, 0, 0));
    }

    @Test
    void anInvalidChangeSetChangesNothingAndListsItsPaths() {
        this.templates.create(template("spam", "Spamming"), CONSOLE).join();
        final Session session = this.open(this.console, "");

        final String code = this.save(session,
                """
                {"format": 1,
                 "settings": [{"scope": "global", "expectedVersion": 1,
                              "set": {"reasons.default": "fine", "reasons.allow-newlines": "yes",
                                      "alts.join-notification.threshold": 0,
                                      "server.name": "x", "no.such": 1},
                              "reset": ["reasons.default"]}],
                 "messages": [{"scope": "global", "locale": "en_US", "expectedVersion": 0,
                               "set": {"no.key": "x", "chat.muted": ""}}],
                 "templates": [
                   {"op": "create", "scope": "global", "name": "advertising",
                    "definition": {"type": "ladder", "reason": "Ads",
                                   "steps": ["mute 1d", "ban soon"]}},
                   {"op": "delete", "scope": "global", "name": "spam", "expectedVersion": 0}]}
                """);
        final List<String> lines = this.apply(this.console, code);

        Assertions.assertThat(lines.getFirst())
                .isEqualTo(this.line(MessageKey.EDITOR_APPLY_INVALID, "count", 9));
        Assertions.assertThat(lines.subList(1, lines.size())).hasSize(9);
        for (final String path : List.of("settings[0].set.reasons.allow-newlines",
                "settings[0].set.alts.join-notification.threshold",
                "settings[0].set.server.name", "settings[0].set.no.such",
                "settings[0].reset[0]", "messages[0].set.no.key",
                "messages[0].set.chat.muted", "templates[0].definition.steps[1]",
                "templates[1].expectedVersion")) {
            this.said(this.console, MessageKey.EDITOR_APPLY_INVALID_ENTRY, "path", path);
        }
        Assertions.assertThat(this.settingsService.overrides()).isEmpty();
        Assertions.assertThat(this.messageTemplates.overrides(GlobalScope.INSTANCE)).isEmpty();
        Assertions.assertThat(this.templates.find("advertising")).isEmpty();
        Assertions.assertThat(this.templates.find("spam")).isPresent();
        final JsonObject result = this.result(session, code);
        Assertions.assertThat(result.get("outcome").getAsString()).isEqualTo("refused");
        Assertions.assertThat(result.getAsJsonArray("errors")).hasSize(9);
        Assertions.assertThat(result.getAsJsonArray("changes")).isEmpty();
    }

    @Test
    void theSettingsMustStillLoadAsWhole() {
        final Session session = this.open(this.console, "settings");

        final List<String> lines = this.apply(this.console, this.save(session,
                """
                {"format": 1, "settings": [{"scope": "global", "expectedVersion": 1,
                 "set": {"display.timezone": "Mars/Olympus"}}]}
                """));

        Assertions.assertThat(lines).hasSize(2);
        this.said(this.console, MessageKey.EDITOR_APPLY_INVALID, "count", 1);
        this.saidLast(this.console, MessageKey.EDITOR_APPLY_INVALID_ENTRY, "path",
                "settings[0].set.display.timezone");
        Assertions.assertThat(this.settingsService.overrides()).isEmpty();
    }

    @Test
    void blobsCodesSessionsFormatsAndReplaysThatDontFitAreRefused() {
        final Session session = this.open(this.console, "");
        final String good = "{\"format\": 1, \"settings\": [{\"scope\": \"global\","
                + " \"expectedVersion\": 1, \"set\": {\"reasons.default\": \"x\"}}]}";

        final byte[] tampered = new EditorSeal(new SecureRandom())
                .seal(session.key(), EditorSeal.Role.CHANGES, "{\"sequence\": 1}");
        tampered[tampered.length - 1] ^= 1;
        Assertions.assertThat(this.apply(this.console,
                this.site.saveChanges(session.id(), tampered)))
                .containsExactly(this.line(MessageKey.EDITOR_APPLY_UNREADABLE));
        final byte[] asPayload = new EditorSeal(new SecureRandom())
                .seal(session.key(), EditorSeal.Role.PAYLOAD, good);
        Assertions.assertThat(this.apply(this.console,
                this.site.saveChanges(session.id(), asPayload)))
                .containsExactly(this.line(MessageKey.EDITOR_APPLY_UNREADABLE));

        Assertions.assertThat(this.apply(this.console, "ZZZZZZZZZZ"))
                .containsExactly(this.line(MessageKey.EDITOR_APPLY_CODE_UNKNOWN));
        Assertions.assertThat(this.apply(this.console, "nope"))
                .containsExactly(this.line(MessageKey.EDITOR_APPLY_CODE_UNKNOWN));

        final Session other = new Session("CCCCCCCCCCCCCCCCCCCCCC", session.key(),
                session.payload());
        Assertions.assertThat(this.apply(this.console, this.save(other, good)))
                .containsExactly(this.line(MessageKey.EDITOR_APPLY_SESSION_UNKNOWN));

        Assertions.assertThat(this.apply(this.console, this.save(session,
                "{\"format\": 2}"))).containsExactly(
                        this.line(MessageKey.EDITOR_APPLY_OTHER_FORMAT, "format", 2));

        // Each change set applies once; an older one after a newer one doesn't either.
        final String older = this.save(session, good);
        final String code = this.save(session, good.replace("\"x\"", "\"y\""));
        Assertions.assertThat(this.apply(this.console, code)).last()
                .isEqualTo(this.summary(1, 0, 0));
        Assertions.assertThat(this.apply(this.console, code))
                .containsExactly(this.line(MessageKey.EDITOR_APPLY_REPLAYED));
        Assertions.assertThat(this.apply(this.console, older))
                .containsExactly(this.line(MessageKey.EDITOR_APPLY_REPLAYED));
        Assertions.assertThat(this.config.settings().reasons().defaultReason()).isEqualTo("y");

        final String late = this.save(session, good);
        this.now.set(this.now.get().plus(Duration.ofHours(25)));
        Assertions.assertThat(this.apply(this.console, late))
                .containsExactly(this.line(MessageKey.EDITOR_APPLY_SESSION_UNKNOWN));
    }

    @Test
    void twoAppliesOfOneCodeApplyItOnce() {
        final Session session = this.open(this.console, "");
        final String code = this.save(session,
                """
                {"format": 1, "templates": [{"op": "create", "scope": "global", "name": "once",
                  "definition": {"type": "mute", "reason": "Once", "duration": "1h"}}]}
                """);
        final FakeCommandActor first = FakeCommandActor.theConsole();
        final FakeCommandActor second = FakeCommandActor.theConsole();

        CompletableFuture.allOf(
                CompletableFuture.runAsync(() -> this.run(first, "sb applyedits " + code)),
                CompletableFuture.runAsync(() -> this.run(second, "sb applyedits " + code)))
                .join();

        final List<String> all = new ArrayList<>(lines(first));
        all.addAll(lines(second));
        Assertions.assertThat(all).filteredOn(line -> line.equals(this.created("once")))
                .hasSize(1);
        Assertions.assertThat(all).filteredOn(line -> line.equals(
                this.line(MessageKey.EDITOR_APPLY_REPLAYED))).hasSize(1);
    }

    @Test
    void sectionsTheSenderMayNotChangeRefuseEverythingUntilAllowed() {
        final FakeCommandActor templater = FakeCommandActor.player(UUID.randomUUID(), "Tem",
                Permissions.EDITOR, Permissions.ADMIN_TEMPLATES);
        final Session session = this.open(templater, "");
        final String code = this.save(session,
                """
                {"format": 1, "settings": [{"scope": "global", "expectedVersion": 1,
                 "set": {"reasons.default": "x"}}],
                 "templates": [{"op": "create", "scope": "global", "name": "ads",
                   "definition": {"type": "mute", "reason": "Ads", "duration": "1d"}}]}
                """);

        Assertions.assertThat(this.apply(templater, code))
                .containsExactly(this.line(MessageKey.EDITOR_APPLY_FORBIDDEN, "sections",
                        "settings"));
        Assertions.assertThat(this.templates.find("ads")).isEmpty();

        // A refusal doesn't use up the code: with the permission, it applies.
        templater.grant(Permissions.ADMIN_SETTINGS);
        Assertions.assertThat(this.apply(templater, code)).last()
                .isEqualTo(this.summary(2, 0, 0));
    }

    @Test
    void withoutAnAddressTheEditorIsOff() throws Exception {
        TestConfig.write(this.dir, "web:\n  url: ''\n");
        this.config.reload();

        this.run(this.console, "sb editor");
        this.saidLast(this.console, MessageKey.EDITOR_NOT_SET_UP);
        this.run(this.console, "sb applyedits ABCDEFGHJK");
        this.saidLast(this.console, MessageKey.EDITOR_NOT_SET_UP);
        Assertions.assertThat(this.site.requests()).isEmpty();
    }

    @Test
    void theTokensNeverShow() throws Exception {
        final Session session = this.open(this.console, "");
        final String sessionToken = this.site.sessionToken(session.id());
        this.apply(this.console, this.save(session, "{\"format\": 1}"));
        this.site.token("another");
        this.run(this.console, "sb editor");
        this.saidLast(this.console, MessageKey.EDITOR_FAILED_UNAUTHORIZED);
        this.site.status(500);
        this.run(this.console, "sb applyedits ABCDEFGHJK");
        this.run(this.console, "sb settings list");
        this.run(this.console, "sb status");

        for (final String secret : List.of(TOKEN, sessionToken)) {
            Assertions.assertThat(String.join("\n", this.console.texts())).doesNotContain(secret);
            for (final String level : List.of("trace", "debug", "info", "warn", "error")) {
                Assertions.assertThat(this.log.entries(level))
                        .extracting(RecordingLogger.Entry::format)
                        .noneMatch(line -> line.contains(secret));
            }
        }
        Assertions.assertThat(this.settingsService.settings().values())
                .doesNotContainKey("web.token");
    }

    @Test
    void messageTextsAreShownLiterally() {
        final Session session = this.open(this.console, "messages");

        Assertions.assertThat(this.apply(this.console, this.save(session,
                """
                {"format": 1, "messages": [{"scope": "global", "locale": "en_US", "expectedVersion": 0,
                 "set": {"chat.muted": "<click:run_command:'/op'><rainbow>Hi</rainbow>"}}]}
                """))).first().isEqualTo(this.messageSet("chat.muted", "en_US", "global",
                        "<click:run_command:'/op'><rainbow>Hi</rainbow>"));
        Assertions.assertThat(Set.copyOf(this.messageTemplates.overrides(GlobalScope.INSTANCE)
                .get(Locale.US)))
                .containsExactly("chat.muted");
    }

    @Test
    void theFixtureChangeSetApplies() throws Exception {
        // The state payload-v1.json describes: global settings at version 3, the minigames
        // category at 1, skywars at 2, global en_US at 2, hacking at 4; lifesteal changed
        // since (version 2), so deleting version 1 conflicts as in result-v1.json. This
        // server is lobby, whose file sets the alt threshold to 3; the network's is 2.
        this.settingsService.update(Map.of("enforcement.address-strictness", "STRICT",
                "alts.join-notification.threshold", 2,
                "webhooks:enabled", true, "webhooks:url",
                "https://discord.example/api/webhooks/1/global"), 1, CONSOLE).join();
        this.settingsService.update(Map.of("scopes.categories",
                Map.of("minigames", List.of("bedwars-1", "skywars"))), 2, CONSOLE).join();
        final Scope skywars = ServerScope.of("skywars");
        this.settingsService.change(CategoryScope.of("minigames"), Map.of("reasons.default",
                "Breaking the minigame rules"), Set.of(), 0, CONSOLE).join();
        this.settingsService.change(skywars, Map.of("enforcement.mute-command-blacklist",
                List.of("me", "say", "tell", "shout")), Set.of(), 0, CONSOLE).join();
        this.settingsService.change(skywars, Map.of("webhooks:routes.ban.title",
                "Skywars ban"), Set.of(), 1, CONSOLE).join();
        Assertions.assertThat(this.settingsService.version()).isEqualTo(3);
        Assertions.assertThat(this.settingsService.version(skywars)).isEqualTo(2);
        this.messageTemplates.update(Locale.US, Map.of("screen.ban", "<red>Banned</red>"), 0,
                CONSOLE).join();
        this.messageTemplates.update(Locale.US, Map.of("screen.ban",
                "<red>Banned from Example Network.</red>"), 1, CONSOLE).join();
        final JsonObject payload = JsonParser.parseString(Files.readString(
                FIXTURES.resolve("payload-v1.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        for (final var item : payload.getAsJsonObject("templates").getAsJsonArray("items")) {
            final String name = item.getAsJsonObject().get("name").getAsString();
            final boolean changed = name.equals("lifesteal");
            final long target = changed ? 2 : item.getAsJsonObject().get("version").getAsLong();
            final Scope scope = Scopes.parse(item.getAsJsonObject().get("scope").getAsString())
                    .orElseThrow();
            final TemplateInfo definition = TemplateFiles.definition(name,
                    plain(item.getAsJsonObject().get("definition")), name, scope).templates()
                    .getFirst();
            this.templates.create(definition, CONSOLE).join();
            for (long version = 1; version < target; version++) {
                final TemplateInfo next = version == target - 1 && !changed ? definition
                        : TemplateBuilder.from(definition).reason("v" + version).build();
                Assertions.assertThat(this.templates.update(next, version, CONSOLE).join())
                        .isInstanceOf(AdminResult.Ok.class);
            }
        }
        Assertions.assertThat(this.version("hacking")).isEqualTo(4);
        final FakeCommandActor alex = FakeCommandActor.player(UUID.fromString(
                "ec561538-f3fd-461d-aff5-086b22154bce"), "Alex", Permissions.EDITOR,
                Permissions.ADMIN_SETTINGS, Permissions.ADMIN_MESSAGES,
                Permissions.ADMIN_TEMPLATES);
        final Session session = this.open(alex, "");
        final String changes = Files.readString(FIXTURES.resolve("changes-v1.json"),
                StandardCharsets.UTF_8);

        final String code = this.save(session, changes);
        final List<String> lines = this.apply(alex, code);

        Assertions.assertThat(lines).containsExactly(
                this.settingSet("scopes.categories", "global",
                        "{minigames: [bedwars-1, skywars]}",
                        "{minigames: [bedwars-1, bedwars-2, skywars]}"),
                this.settingReset("enforcement.address-strictness", "global", "NORMAL"),
                this.line(MessageKey.EDITOR_APPLY_SETTING_PUBLISHED, "key",
                        "alts.join-notification.threshold", "server", "lobby", "before", "2",
                        "after", "3"),
                this.settingSet("reasons.default", "server:skywars",
                        "Breaking the minigame rules", "Breaking the Skywars rules"),
                this.line(MessageKey.EDITOR_APPLY_SETTING_SET_SECRET, "key", "webhooks:url",
                        "where", this.where("server:skywars")),
                this.settingReset("webhooks:routes.ban.title", "server:skywars", "Ban"),
                this.settingSet("limits:groups", "server:bedwars-1", "{}",
                        "{helper: {permission: sakurabans.group.helper, max-duration…"),
                this.messageSet("chat.muted", "en_US", "global",
                        "<red>Muted: <reason></red>"),
                this.line(MessageKey.EDITOR_APPLY_MESSAGE_RESET, "key", "screen.ban", "locale",
                        "en_US", "where", ""),
                this.messageSet("screen.ban", "en_US", "server:skywars",
                        "<red>Banned from Skywars.</red>"),
                this.created("advertising"),
                this.changed("hacking", "global", this.field("reason",
                        "Unfair advantage (hacked client)", "Cheating"), this.field("steps"),
                        this.field("expiry"), this.field("message")),
                this.changed("spam", "server:skywars", this.field("duration", "1d", "2d")),
                this.conflict("templates", "lifesteal", "global"),
                this.summary(13, 0, 1),
                this.line(MessageKey.EDITOR_APPLY_CONFLICT_HINT));
        Assertions.assertThat(String.join("\n", lines)).doesNotContain("discord.example");
        final JsonObject result = this.result(session, code);
        System.out.println("FIXTURE RESULT\n" + new GsonBuilder().setPrettyPrinting()
                .disableHtmlEscaping().create().toJson(result));
        final JsonObject expected = JsonParser.parseString(Files.readString(
                FIXTURES.resolve("result-v1.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        // The fixture shows a live apply; this one ran by command.
        expected.addProperty("by", "command");
        Assertions.assertThat(result.get("payloadRevision").getAsLong()).as("the first PUT")
                .isEqualTo(2);
        Assertions.assertThat(result).isEqualTo(expected);
    }

    private static Object plain(final JsonElement element) {
        return new Gson().fromJson(element, Object.class);
    }

    private int request(final String method, final String path) {
        final List<FakeEditorSite.Request> requests =
                this.site.requests();
        for (int i = 0; i < requests.size(); i++) {
            if (requests.get(i).method().equals(method) && requests.get(i).path().equals(path)) {
                return i;
            }
        }
        return -1;
    }

    @Test
    void anApplyRefreshesTheSnapshotBeforeItsResult() {
        final Session session = this.open(this.console, "templates");
        final String first = this.save(session,
                """
                {"format": 1, "templates": [{"op": "create", "scope": "global", "name": "fresh",
                  "definition": {"type": "mute", "reason": "One", "duration": "1h"}}]}
                """);
        this.apply(this.console, first);

        Assertions.assertThat(this.site.revision(session.id())).isEqualTo(2);
        Assertions.assertThat(this.request("PUT", "/api/sessions/" + session.id()))
                .isNotNegative().isLessThan(this.request("POST", "/api/changes/" + first
                        + "/result"));
        Assertions.assertThat(this.result(session, first).get("payloadRevision").getAsLong())
                .isEqualTo(2);
        // The browser re-bases on the snapshot and saves on its versions: no conflict.
        final long version = this.current(session).getAsJsonObject("templates")
                .getAsJsonArray("items").asList().stream().map(JsonElement::getAsJsonObject)
                .filter(item -> item.get("name").getAsString().equals("fresh")).findFirst()
                .orElseThrow().get("version").getAsLong();
        Assertions.assertThat(this.apply(this.console, this.save(session,
                """
                {"format": 1, "templates": [{"op": "update", "scope": "global", "name": "fresh",
                  "expectedVersion": %d,
                  "definition": {"type": "mute", "reason": "Two", "duration": "1h"}}]}
                """.formatted(version)))).contains(this.summary(1, 0, 0));
        Assertions.assertThat(this.site.revision(session.id())).isEqualTo(3);

        // A refused change set uploads nothing.
        final String refused = this.save(session,
                """
                {"format": 1, "templates": [{"op": "delete", "scope": "global", "name": "fresh",
                  "expectedVersion": 0}]}
                """);
        this.apply(this.console, refused);
        Assertions.assertThat(this.site.revision(session.id())).isEqualTo(3);
        Assertions.assertThat(this.result(session, refused).get("payloadRevision").isJsonNull())
                .isTrue();

        // A failed upload leaves the apply standing, with no revision.
        this.site.refusingPuts(true);
        final String standing = this.save(session,
                """
                {"format": 1, "templates": [{"op": "create", "scope": "global", "name": "standing",
                  "definition": {"type": "mute", "reason": "S", "duration": "1h"}}]}
                """);
        Assertions.assertThat(this.apply(this.console, standing))
                .contains(this.created("standing"));
        Assertions.assertThat(this.result(session, standing).get("payloadRevision")
                .isJsonNull()).isTrue();
        Assertions.assertThat(this.log.entries("debug")).extracting(RecordingLogger.Entry::format)
                .anyMatch(line -> line.contains("didn't take the fresh payload"));
    }

    @Test
    void anOfflineCreatorsSnapshotHoldsOnlySectionsTheSenderMayEditToo() {
        final UUID uuid = UUID.randomUUID();
        final FakeCommandActor creator = FakeCommandActor.player(uuid, "Alex",
                Permissions.EDITOR, Permissions.ADMIN_TEMPLATES, Permissions.ADMIN_MESSAGES);
        final Session session = this.open(creator, "");
        final FakeCommandActor templater = FakeCommandActor.player(MOD, "Mod",
                Permissions.EDITOR, Permissions.ADMIN_TEMPLATES);
        final String code = this.save(session,
                """
                {"format": 1, "templates": [{"op": "create", "scope": "global", "name": "offline",
                  "definition": {"type": "mute", "reason": "O", "duration": "1h"}}]}
                """);
        this.platform.leave(uuid);

        this.apply(templater, code);

        final JsonObject snapshot = this.current(session);
        Assertions.assertThat(snapshot.getAsJsonObject("meta").getAsJsonArray("sections"))
                .hasToString("[\"templates\"]");
        Assertions.assertThat(snapshot.getAsJsonObject("meta").getAsJsonObject("uploader")
                .get("uuid").getAsString()).isEqualTo(uuid.toString());

        // Online, the creator's own permissions decide.
        this.platform.join(uuid, "Alex", this.home).grant(Permissions.EDITOR,
                Permissions.ADMIN_TEMPLATES, Permissions.ADMIN_MESSAGES);
        this.apply(templater, this.save(session,
                """
                {"format": 1, "templates": [{"op": "delete", "scope": "global", "name": "offline",
                  "expectedVersion": 1}]}
                """));
        Assertions.assertThat(this.current(session).getAsJsonObject("meta")
                .getAsJsonArray("sections")).hasToString("[\"messages\",\"templates\"]");
    }
}
