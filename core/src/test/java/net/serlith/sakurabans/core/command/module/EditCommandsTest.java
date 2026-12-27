package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.EvidenceRef;
import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.message.MessageKey;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;

/** /sb info, edit, delete and evidence. */
class EditCommandsTest extends CommandTest {

    private Punishment ban;

    @Override
    protected String configYaml() {
        return
                """
                display:
                  id-style: BOTH
                """;
    }

    @BeforeEach
    void fixture() {
        this.known(STEVE, "Steve");
        this.ban = ((PunishResult.Success) this.service.punish(DraftPunishment.builder(
                PunishmentType.BAN, PlayerVictim.of(STEVE), MODERATOR).reason("hacking")
                .duration(Duration.ofDays(1)).build(), PunishOptions.defaults()).join())
                .punishment();
    }

    private Punishment current() {
        return this.service.byId(this.ban.id()).join().orElseThrow();
    }

    @Test
    void infoShowsDetailsEvidenceAndChanges() {
        this.service.attachEvidence(this.ban.id(), EvidenceRef.of("https://example.org/a"),
                MODERATOR).join();
        final String code = this.ban.displayId().substring(this.ban.displayId().indexOf('/') + 1);

        this.run(this.console, "sb info #" + code);

        Assertions.assertThat(String.join("\n", this.console.texts()))
                .contains(this.ban.displayId(), "hacking");
        this.said(this.console, MessageKey.INFO_EVIDENCE, "uri", "https://example.org/a");
        this.said(this.console, MessageKey.INFO_AUDIT_HEADER);
        this.said(this.console, MessageKey.INFO_AUDIT_ENTRY, "action", "create");
        this.said(this.console, MessageKey.INFO_AUDIT_ENTRY, "action", "evidence_attach");
    }

    @Test
    void editsChangeReasonDurationAndScope() {
        this.run(this.console, "sb edit " + this.ban.id() + " reason griefing at spawn");
        Assertions.assertThat(this.current().reason()).isEqualTo("griefing at spawn");

        this.run(this.console, "sb edit " + this.ban.id() + " extend 1d");
        Assertions.assertThat(this.current().expiresAt())
                .contains(this.ban.createdAt().plus(Duration.ofDays(2)));
        this.run(this.console, "sb edit " + this.ban.id() + " duration perm");
        Assertions.assertThat(this.current().permanent()).isTrue();
        this.console.clear();
        this.run(this.console, "sb edit " + this.ban.id() + " extend 1d");
        this.saidLast(this.console, MessageKey.EDIT_PERMANENT);

        this.run(this.console, "sb edit " + this.ban.id() + " scope server:survival");
        Assertions.assertThat(this.current().scope().toString()).contains("survival");
        this.run(this.console, "sb edit nonsense reason x");
        this.saidLast(this.console, MessageKey.COMMAND_NOT_AN_ID, "input", "nonsense");
    }

    @Test
    void deleteNeedsConfirmation() {
        this.run(this.console, "sb delete " + this.ban.id());
        this.saidLast(this.console, MessageKey.DELETE_CONFIRM);
        Assertions.assertThat(this.service.byId(this.ban.id()).join()).isPresent();
        this.run(this.console, "sb delete " + this.ban.id() + " --confirm");
        Assertions.assertThat(this.service.byId(this.ban.id()).join()).isEmpty();
    }

    @Test
    void evidenceIsAddedAndRemoved() {
        this.run(this.console, "sb evidence " + this.ban.id() + " add https://example.org/b");
        Assertions.assertThat(this.current().evidence()).hasSize(1);
        this.run(this.console, "sb evidence " + this.ban.id() + " add https://example.org/b");
        this.saidLast(this.console, MessageKey.EDIT_FAILURE_EVIDENCE_ALREADY_ATTACHED);
        this.run(this.console, "sb evidence " + this.ban.id() + " remove https://example.org/b");
        Assertions.assertThat(this.current().evidence()).isEmpty();
        this.run(this.console, "sb evidence " + this.ban.id() + " add not a uri");
        Assertions.assertThat(this.current().evidence()).isEmpty();
    }

    @Test
    void editsNeverLastLongerThanThousandYears() {
        this.run(this.console, "sb edit " + this.ban.id() + " duration 1001y");
        this.saidLast(this.console, MessageKey.EDIT_FAILURE_TOO_LONG);
        this.run(this.console, "sb edit " + this.ban.id() + " extend 1000y");
        this.saidLast(this.console, MessageKey.EDIT_FAILURE_TOO_LONG);
        this.run(this.console, "sb edit " + this.ban.id() + " extend 1001y");
        Assertions.assertThat(this.console.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_SAKURABANS_DURATION, "input", "1001y"));
        Assertions.assertThat(this.current().expiresAt())
                .contains(this.ban.createdAt().plus(Duration.ofDays(1)));
        this.run(this.console, "sb edit " + this.ban.id() + " duration nonsense");
        this.saidLast(this.console, MessageKey.COMMAND_INVALID, "details", "nonsense");

        this.run(this.console, "sb edit " + this.ban.id() + " duration 1000y");
        Assertions.assertThat(this.current().expiresAt())
                .contains(this.ban.createdAt().plus(Duration.ofDays(365_000)));
        this.run(this.console, "sb edit " + this.ban.id() + " extend 1s");
        this.saidLast(this.console, MessageKey.EDIT_FAILURE_TOO_LONG);
    }

    @Test
    void extendingAnEndedPermanentBanSaysItHasEnded() {
        this.run(this.console, "sb edit " + this.ban.id() + " duration perm");
        this.run(this.console, "unban Steve");
        Assertions.assertThat(this.current().end()).isPresent();

        this.console.clear();
        this.run(this.console, "sb edit " + this.ban.id() + " extend 1h");
        this.saidLast(this.console, MessageKey.EDIT_FAILURE_NOT_ACTIVE);
    }

    @Test
    void infoOfReplacedBanNamesNoRevoker() {
        this.run(this.console, "ban Steve -o -r again");
        this.console.clear();
        this.run(this.console, "sb info " + this.ban.id());
        this.said(this.console, MessageKey.INFO_ENDED_UNATTRIBUTED, "end", "superseded");
        this.neverSaid(this.console, MessageKey.INFO_ENDED);

        this.run(this.console, "unban Steve -r appealed");
        final long second = this.service.query(net.serlith.sakurabans.api.punish.PunishmentQuery
                .builder().build()).join().items().stream()
                .filter(punishment -> punishment.id() != this.ban.id()).findFirst()
                .orElseThrow().id();
        this.console.clear();
        this.run(this.console, "sb info " + second);
        this.said(this.console, MessageKey.INFO_ENDED, "end", "revoked", "revoker",
                this.consoleName(), "revoke_reason", "appealed");
    }
}
