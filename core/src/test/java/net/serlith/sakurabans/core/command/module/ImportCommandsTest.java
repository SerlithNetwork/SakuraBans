package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.importer.FakeSource;
import net.serlith.sakurabans.core.importer.ImportSources;
import net.serlith.sakurabans.core.importer.ImportedPunishment;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.function.Predicate;

/** /sb import. */
class ImportCommandsTest extends CommandTest {

    private final FakeSource source = new FakeSource();

    @Override
    protected ImportSources importSources() {
        for (final String id : List.of("1", "2")) {
            this.source.row(reader -> reader.punishment(new ImportedPunishment(
                    PunishmentType.BAN, PlayerVictim.of(STEVE), ConsoleOperator.INSTANCE,
                    this.now.get().minus(Duration.ofDays(1)), null, GlobalScope.INSTANCE,
                    "&cbye", false, null, null,
                    FakeSource.ID + ":bans:" + id)));
        }
        return new ImportSources(List.of(this.source));
    }

    @Test
    void unknownSourcesListTheKnownOnes() {
        this.run(this.console, "sb import nope");

        Assertions.assertThat(this.console.last()).matches(this.saying(
                MessageKey.IMPORT_UNKNOWN_SOURCE, "source", "nope")).contains("self, fake");
    }

    @Test
    void anImportShowsWhatItReadsAndRunsOnceConfirmed() {
        this.run(this.console, "sb import fake");
        this.saidLast(this.console, MessageKey.IMPORT_CONFIRM, "source", "fake", "rows",
                "rows 2");
        Assertions.assertThat(this.count(SakuraTables.PUNISHMENTS)).isZero();

        this.run(this.console, "sb import fake --confirm");

        this.said(this.console, MessageKey.IMPORT_STARTED, "source", "fake");
        eventually(() -> this.saying(MessageKey.IMPORT_REPORT, "source", "fake")
                .test(this.console.last()));
        this.saidLast(this.console, MessageKey.IMPORT_REPORT, "source", "fake", "imported", 2,
                "skipped", 0);
        Assertions.assertThat(this.count(SakuraTables.PUNISHMENTS)).isEqualTo(2);
    }

    @Test
    void dryRunsNeedNoConfirmationAndStoreNothing() {
        this.run(this.console, "sb import fake --dry-run");

        eventually(() -> this.saying(MessageKey.IMPORT_REPORT_DRY_RUN, "source", "fake")
                .test(this.console.last()));
        this.saidLast(this.console, MessageKey.IMPORT_REPORT_DRY_RUN, "imported", 2);
        Assertions.assertThat(this.count(SakuraTables.PUNISHMENTS)).isZero();
    }

    @Test
    void playersGetTheReportAndTheConsoleGetsCopies() {
        final FakeCommandActor admin = FakeCommandActor.player(MOD, "Mod",
                Permissions.ADMIN_IMPORT);
        this.run(admin, "sb import fake");
        this.run(admin, "sb import fake --confirm");

        final Predicate<String> report = this.saying(MessageKey.IMPORT_REPORT, "source", "fake");
        eventually(() -> report.test(admin.last()));
        eventually(() -> this.platform.consoleMessages().stream()
                .anyMatch(message -> report.test(plain(message))));
    }

    @Test
    void sourcesWithoutSettingsSayWhatToSet() {
        this.run(this.console, "sb import self --confirm");

        this.saidLast(this.console, MessageKey.IMPORT_NOT_CONFIGURED, "details", "self");
    }

    @Test
    void importingNeedsThePermission() {
        final FakeCommandActor player = FakeCommandActor.player(ALEX, "Alex");

        this.run(player, "sb import fake");

        Assertions.assertThat(player.last()).doesNotContain("reads");
        Assertions.assertThat(this.count(SakuraTables.PUNISHMENTS)).isZero();
    }
}
