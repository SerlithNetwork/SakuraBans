package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.CategoryScope;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.model.ServerScope;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.api.template.TemplateDuration;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.TemplateBuilder;
import net.serlith.sakurabans.core.permission.Permissions;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** {@code --template} and reason shortcuts in punish commands, and /sb templates. */
class TemplateCommandsTest extends CommandTest {

    @Override
    protected String configYaml() {
        return
                """
                reasons:
                  shortcuts:
                    griefing: Griefing
                """;
    }

    @BeforeEach
    void fixture() {
        this.known(STEVE, "Steve");
        this.templates.create(TemplateBuilder.preset("hacking", PunishmentType.BAN)
                .reason("Hacking")
                .duration(TemplateDuration.fixed(Duration.ofDays(7)))
                .build(), CONSOLE).join();
        this.templates.create(TemplateBuilder.preset("secret", PunishmentType.BAN)
                .reason("Reason")
                .permissionRequired(true).build(), CONSOLE).join();
    }

    private List<Punishment> all() {
        return this.service.query(PunishmentQuery.builder().build()).join().items();
    }

    @Test
    void templatesDecideDurationAndDefaultReason() {
        this.run(this.console, "ban Steve --template hacking -r caught on camera");

        Assertions.assertThat(this.all()).singleElement().satisfies(ban -> {
            Assertions.assertThat(ban.reason()).isEqualTo("caught on camera");
            Assertions.assertThat(ban.expiresAt()).hasValue(this.now.get()
                    .plus(Duration.ofDays(7)));
            Assertions.assertThat(ban.template()).isPresent();
        });
    }

    @Test
    void wrongTypesPermissionsAndShortcutsAreHandled() {
        this.run(this.console, "mute Steve -t hacking");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_TEMPLATE_TYPE, "name", "hacking",
                "type", this.rendered(MessageKey.TYPE_BAN), "command", "ban");

        final FakeCommandActor mod = FakeCommandActor.player(UUID.randomUUID(), "Mod")
                .grant(Permissions.punish(PunishmentType.BAN));
        this.run(mod, "ban Steve --template secret");
        this.saidLast(mod, MessageKey.PUNISH_FAILURE_TEMPLATE_NO_PERMISSION, "name", "secret");
        mod.grant(Permissions.template("secret"));
        this.run(mod, "ban Steve --template secret");
        Assertions.assertThat(this.all()).hasSize(1);

        this.run(this.console, "warn Steve --template griefing -r near spawn");
        Assertions.assertThat(this.all()).filteredOn(p -> p.type() == PunishmentType.WARN)
                .singleElement().satisfies(warn -> Assertions.assertThat(warn.reason())
                        .isEqualTo("Griefing near spawn"));
    }

    @Test
    void templatesAreListedImportedAndExported() throws Exception {
        this.run(this.console, "sakurabans templates list");
        this.said(this.console, MessageKey.TEMPLATES_LIST_ENTRY, "name", "hacking", "type",
                this.rendered(MessageKey.TYPE_BAN), "ladder", "7d");

        Files.writeString(this.dir.resolve("templates.yml"),
                """
                templates:
                  spam:
                    type: mute
                    reason: Reason
                    duration: 1h
                  misconduct:
                    type: ladder
                    reason: Reason
                    steps: [warn, kick, ban 7d]
                """);
        this.run(this.console, "sakurabans templates import");
        this.saidLast(this.console, MessageKey.TEMPLATES_IMPORT_CONFIRM, "count", 2);
        Assertions.assertThat(this.templates.template("spam")).isEmpty();
        this.run(this.console, "sakurabans templates import --confirm");
        this.saidLast(this.console, MessageKey.TEMPLATES_IMPORT_DONE, "created", 2, "updated", 0);
        Assertions.assertThat(this.templates.template("spam")).isPresent();
        this.console.clear();
        this.run(this.console, "sakurabans templates list");
        this.said(this.console, MessageKey.TEMPLATES_LIST_ENTRY, "name", "misconduct", "type",
                this.rendered(MessageKey.TEMPLATES_LIST_LADDER), "ladder",
                "warn → kick → ban 7d");

        this.run(this.console, "sakurabans templates export");
        this.saidLast(this.console, MessageKey.TEMPLATES_EXPORT_DONE, "count", 4);
        try (var files = Files.list(this.dir.resolve("exports"))) {
            Assertions.assertThat(files).hasSize(1);
        }
    }

    @Test
    void listImportAndExportTakeScopes() throws Exception {
        this.templates.create(TemplateBuilder.preset("hacking", PunishmentType.BAN)
                .reason("Hacking in Skywars").variant(ServerScope.of("skywars")).build(),
                CONSOLE).join();
        this.run(this.console, "sakurabans templates list");
        this.said(this.console, MessageKey.TEMPLATES_LIST_VARIANTS, "scopes",
                "server:skywars");
        this.console.clear();
        this.run(this.console, "sakurabans templates list server:skywars");
        this.said(this.console, MessageKey.TEMPLATES_LIST_HEADER_SCOPE, "scope",
                "server:skywars", "count", 1);
        this.said(this.console, MessageKey.TEMPLATES_LIST_ENTRY, "name", "hacking", "reason",
                "Hacking in Skywars");
        this.run(this.console, "sakurabans templates list category:none");
        this.saidLast(this.console, MessageKey.TEMPLATES_LIST_EMPTY_SCOPE, "scope",
                "category:none");

        this.run(this.console, "sakurabans templates export server:skywars");
        this.saidLast(this.console, MessageKey.TEMPLATES_EXPORT_DONE, "count", 1);
        this.run(this.console, "sakurabans templates export");
        this.saidLast(this.console, MessageKey.TEMPLATES_EXPORT_DONE, "count", 2);
        this.run(this.console, "sakurabans templates export --all");
        this.saidLast(this.console, MessageKey.TEMPLATES_EXPORT_DONE, "count", 3);

        Files.writeString(this.dir.resolve("templates.yml"),
                """
                templates:
                  spam: {type: mute, reason: Spamming, duration: 1h}
                variants:
                  category:games:
                    spam: {type: mute, reason: Spamming in games}
                """);
        this.run(this.console, "sakurabans templates import category:games");
        this.run(this.console, "sakurabans templates import category:games --confirm");
        Assertions.assertThat(this.console.texts()).anySatisfy(line ->
                Assertions.assertThat(line).contains("needs one"));
        this.run(this.console, "sakurabans templates import --all");
        this.run(this.console, "sakurabans templates import --all --confirm");
        this.saidLast(this.console, MessageKey.TEMPLATES_IMPORT_DONE, "created", 2, "updated", 0);
        Assertions.assertThat(this.templates.find("spam", CategoryScope.of("games"))
                .orElseThrow().template().reason()).isEqualTo("Spamming in games");
    }
}
