package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.event.PunishmentRevokedEvent;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.model.Visibility;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.api.template.TemplateDuration;
import net.serlith.sakurabans.api.template.TemplateStep;
import net.serlith.sakurabans.api.template.TemplateType;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.TemplateBuilder;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.sync.SyncPacket;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

/**
 * Flag, else template, else {@code notifications.silent-by-default}: the visibility every
 * combination is announced with, for the global default of the subclass.
 */
abstract class VisibilityResolutionTest extends CommandTest {

    /** The global default the subclass runs with. */
    abstract boolean silentByDefault();

    @Override
    protected String configYaml() {
        return "notifications:\n  silent-by-default: " + this.silentByDefault() + "\n";
    }

    @BeforeEach
    void victim() {
        this.known(STEVE, "Steve");
    }

    private Punishment only() {
        final List<Punishment> all = this.service.query(PunishmentQuery.builder()
                .pageSize(100).build()).join().items();
        return Assertions.assertThat(all).singleElement().actual();
    }

    private Visibility lastRevoked() {
        return this.events(PunishmentRevokedEvent.class).getLast().visibility();
    }

    private static Stream<Arguments> cases() {
        // flag (null: none), template silent: none / absent / true / false
        final String[] flags = {null, "-s", "--hide", "--quiet", "-p"};
        final String[] templates = {"none", "absent", "true", "false"};
        final Stream.Builder<Arguments> all = Stream.builder();
        for (final String flag : flags) {
            for (final String template : templates) {
                all.add(Arguments.of(flag, template));
            }
        }
        return all.build();
    }

    @ParameterizedTest(name = "flag {0}, template {1}")
    @MethodSource("cases")
    void flagThenTemplateThenGlobal(final String flag, final String template) {
        final TemplateBuilder preset = TemplateBuilder.preset("raid", PunishmentType.BAN)
                .reason("Raid");
        preset.silent(switch (template) {
            case "true" -> Boolean.TRUE;
            case "false" -> Boolean.FALSE;
            default -> null;
        });
        this.templates.create(preset.build(), CONSOLE).join();
        final String use = template.equals("none") ? " -r x" : " -t raid";

        this.run(this.console, "ban Steve " + (flag == null ? "" : flag + " ") + use);

        final Visibility expected;
        if (flag != null) {
            expected = switch (flag) {
                case "-s" -> Visibility.SILENT;
                case "--hide" -> Visibility.HIDDEN;
                case "--quiet" -> Visibility.QUIET;
                default -> Visibility.NORMAL;
            };
        } else {
            expected = switch (template) {
                case "true" -> Visibility.SILENT;
                case "false" -> Visibility.NORMAL;
                default -> this.silentByDefault() ? Visibility.SILENT : Visibility.NORMAL;
            };
        }
        // The API event and the packet to the other instances carry it; the row doesn't.
        final Punishment ban = this.only();
        Assertions.assertThat(this.announced(ban)).isEqualTo(expected);
        Assertions.assertThat(this.published).contains(
                new SyncPacket.PunishmentEnforcePacket(ban.id(), null, expected));
    }

    @ParameterizedTest(name = "unban {0}")
    @MethodSource("revokeCases")
    void revokesFollowTheFlagThenTheGlobalDefault(final String flag) {
        this.run(this.console, "ban Steve --quiet -r x");

        this.run(this.console, "unban Steve " + flag);

        final Visibility expected = switch (flag) {
            case "-s" -> Visibility.SILENT;
            case "-p" -> Visibility.NORMAL;
            case "--hide" -> Visibility.HIDDEN;
            case "--quiet" -> Visibility.QUIET;
            default -> this.silentByDefault() ? Visibility.SILENT : Visibility.NORMAL;
        };
        Assertions.assertThat(this.lastRevoked()).isEqualTo(expected);
    }

    private static Stream<String> revokeCases() {
        return Stream.of("", "-s", "-p", "--hide", "--quiet");
    }

    @Test
    void ladderStepsFollowTheLaddersSilentSetting() {
        this.templates.create(TemplateBuilder.ladder("abuse").reason("Abuse").silent(true)
                .steps(List.of(TemplateStep.of(TemplateType.BAN, TemplateDuration.permanent())))
                .build(), CONSOLE).join();

        this.run(this.console, "punish Steve abuse");
        Assertions.assertThat(this.announced(this.only())).isEqualTo(Visibility.SILENT);
        this.run(this.console, "unban Steve --quiet");
        this.run(this.console, "punish Steve abuse -p");
        Assertions.assertThat(this.service.query(PunishmentQuery.builder().pageSize(10).build())
                .join().items()).extracting(this::announced)
                .containsExactlyInAnyOrder(Visibility.SILENT, Visibility.NORMAL);
    }

    @Test
    void publicWithAnotherVisibilityFlagIsRefused() {
        for (final String other : List.of("-s", "--hide", "--quiet")) {
            this.console.clear();
            this.run(this.console, "ban Steve -p " + other + " -r x");
            this.saidLast(this.console, MessageKey.COMMAND_VISIBILITY_CONFLICT);
        }
        this.console.clear();
        this.run(this.console, "ban Steve -r x");
        this.run(this.console, "unban Steve --public -s");
        this.saidLast(this.console, MessageKey.COMMAND_VISIBILITY_CONFLICT);
        this.console.clear();
        this.run(this.console, "mute Steve -s --public -r x");
        this.saidLast(this.console, MessageKey.COMMAND_VISIBILITY_CONFLICT);
        Assertions.assertThat(this.service.query(PunishmentQuery.builder().pageSize(10).build())
                .join().items()).singleElement()
                .satisfies(ban -> Assertions.assertThat(ban.type())
                        .isEqualTo(PunishmentType.BAN));
        this.run(this.console, "punish Steve nothing -p -s");
        this.saidLast(this.console, MessageKey.COMMAND_VISIBILITY_CONFLICT);
    }

    @Test
    void theFlagNeedsItsPermission() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.punish(PunishmentType.BAN), Permissions.revoke(PunishmentType.BAN));

        this.run(mod, "ban Steve -p -r x");
        Assertions.assertThat(mod.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_FLAG_NO_PERMISSION));
        Assertions.assertThat(this.service.query(PunishmentQuery.builder().pageSize(10).build())
                .join().items()).isEmpty();
        this.run(mod, "ban Steve -r x");
        this.run(mod, "unban Steve -p");
        Assertions.assertThat(mod.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_FLAG_NO_PERMISSION));

        mod.grant(Permissions.flag(PunishmentType.BAN, "public"));
        this.run(mod, "unban Steve -p");
        Assertions.assertThat(this.lastRevoked()).isEqualTo(Visibility.NORMAL);
    }
}
