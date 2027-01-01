package net.serlith.sakurabans.core.punish;

import net.serlith.sakurabans.api.model.Actor;
import net.serlith.sakurabans.api.model.EndKind;
import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.sync.SyncPacket;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

/** {@code warnings.actions-run-as: OPERATOR} and {@code warnings.delete-after-action}. */
class WarningActionOptionsTest extends ServiceTest {

    @Override
    protected String configYaml() {
        return
                """
                notifications:
                  public: []
                warnings:
                  actions:
                    2: ["tempmute {victim} 1h {count} warnings"]
                  actions-run-as: OPERATOR
                  delete-after-action: true
                """;
    }

    private Punishment warn() {
        return this.warn(MODERATOR);
    }

    private Punishment warn(final Actor actor) {
        final PunishResult result = this.service.punish(DraftPunishment.builder(
                PunishmentType.WARN, PlayerVictim.of(STEVE), actor).reason("spam").build(),
                PunishOptions.defaults()).join();
        Assertions.assertThat(result).isInstanceOf(PunishResult.Success.class);
        return ((PunishResult.Success) result).punishment();
    }

    private long active() {
        return this.punishments.activeWarnings(STEVE, Long.MAX_VALUE, this.clock.instant())
                .join();
    }

    @Test
    void onlineOperatorsRunTheirActions() {
        this.names.put(STEVE, "Steve");

        this.warn();
        this.warn();

        this.eventually(() -> !this.platform.playerCommands().isEmpty());
        Assertions.assertThat(this.platform.playerCommands())
                .containsExactly("Mod: tempmute Steve 1h 2 warnings");
        Assertions.assertThat(this.platform.consoleCommands()).isEmpty();
    }

    @Test
    void theConsoleRunsThemForOperatorsWhoArentOnlinePlayers() {
        this.names.put(STEVE, "Steve");

        this.warn(CONSOLE);
        this.warn(CONSOLE);

        this.eventually(() -> !this.platform.consoleCommands().isEmpty());
        Assertions.assertThat(this.platform.consoleCommands())
                .containsExactly("tempmute Steve 1h 2 warnings");
        Assertions.assertThat(this.platform.playerCommands()).isEmpty();
    }

    @Test
    void countedWarningsEndAndTheCountStartsOver() {
        final Punishment first = this.warn();
        Assertions.assertThat(this.active()).isOne();
        final Punishment second = this.warn();

        this.eventually(() -> this.active() == 0);
        for (final Punishment warning : new Punishment[] {first, second}) {
            Assertions.assertThat(this.service.byId(warning.id()).join().orElseThrow().end())
                    .hasValueSatisfying(end -> Assertions.assertThat(end.kind())
                            .isEqualTo(EndKind.SUPERSEDED));
        }
        this.eventually(() -> this.published.stream()
                .anyMatch(SyncPacket.PunishmentsEndedPacket.class::isInstance));
        Assertions.assertThat(this.published)
                .filteredOn(SyncPacket.PunishmentsEndedPacket.class::isInstance)
                .singleElement().satisfies(packet -> Assertions.assertThat(
                        ((SyncPacket.PunishmentsEndedPacket) packet).punishmentIds())
                        .containsExactly(first.id(), second.id()));

        this.warn();
        Assertions.assertThat(this.active()).isOne();
        Assertions.assertThat(this.platform.playerCommands()).hasSize(1);
    }
}
