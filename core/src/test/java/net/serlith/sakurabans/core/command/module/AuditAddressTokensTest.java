package net.serlith.sakurabans.core.command.module;

import com.google.gson.JsonParser;
import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.core.admin.EditorService;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.model.AuditAction;
import net.serlith.sakurabans.core.model.SubjectType;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/** Audit values name a single address by a token that readers resolve (D46). */
class AuditAddressTokensTest extends CommandTest {

    private InetAddress banned;
    private InetAddress mixed;
    private InetAddress allowed;
    private InetAddress lookalike;

    @Override
    protected String configYaml() {
        return "display:\n  censor-ip-addresses: true\n";
    }

    @BeforeEach
    void addresses() throws Exception {
        this.banned = InetAddress.getByName("1.2.3.4");
        this.mixed = InetAddress.getByName("198.51.100.61");
        this.allowed = InetAddress.getByName("198.51.100.62");
        this.lookalike = InetAddress.getByName("11.2.3.40");
    }

    private void punish(final Victim victim) {
        Assertions.assertThat(this.service.punish(DraftPunishment.builder(PunishmentType.BAN,
                victim, MODERATOR).reason("tokens").build(), PunishOptions.defaults()).join())
                .isInstanceOf(PunishResult.Success.class);
    }

    private String token(final InetAddress address) {
        return "addr:" + this.hasher.hex(address);
    }

    /** An address ban, a composite ban, an allow-list add and remove, an unlink. */
    private void seed() {
        final UUID bob = UUID.randomUUID();
        this.players.recordConnection(STEVE, "Steve", this.now.get(), this.banned, null).join();
        this.players.recordConnection(ALEX, "Alex", this.now.get(), this.lookalike, null).join();
        this.players.recordConnection(bob, "Bob", this.now.get(), this.mixed, null).join();
        this.punish(AddressVictim.of(this.banned));
        this.punish(AddressVictim.of(this.lookalike));
        this.punish(CompositeVictim.of(ALEX, this.mixed));
        this.allowList.allow(this.allowed, MODERATOR, "office").join();
        this.allowList.disallow(this.allowed, MODERATOR).join();
        this.players.forget(bob, this.mixed, MODERATOR, this.now.get()).join();
        this.names.put(STEVE, "Steve");
        this.names.put(ALEX, "Alex");
        this.names.put(bob, "Bob");
    }

    private String stored() {
        final List<String> rows = this.read(dsl -> dsl.select(SakuraTables.AUDIT_LOG.SUBJECT_ID,
                        SakuraTables.AUDIT_LOG.OLD_VALUE, SakuraTables.AUDIT_LOG.NEW_VALUE)
                .from(SakuraTables.AUDIT_LOG)
                .fetch(row -> row.value1() + " " + row.value2() + " " + row.value3()));
        return String.join("\n", rows);
    }

    private String output(final FakeCommandActor actor, final String line) {
        actor.clear();
        this.run(actor, line);
        return String.join("\n", actor.texts());
    }

    private FakeCommandActor auditor(final String... more) {
        final FakeCommandActor actor = FakeCommandActor.player(UUID.randomUUID(), "Auditor",
                Permissions.ADMIN_AUDIT);
        actor.grant(more);
        return actor;
    }

    @Test
    void newEntriesHoldTokensAndNoAddressText() {
        this.seed();

        final String stored = this.stored();
        Assertions.assertThat(stored)
                .contains("BAN " + this.token(this.banned) + " ")
                .contains("BAN " + this.token(this.lookalike) + " ")
                .contains(ALEX + "@" + this.token(this.mixed))
                .contains(this.token(this.mixed) + " null")
                .doesNotContain("1.2.3.4", "11.2.3.40", "198.51.100.61", "198.51.100.62");
        // An allow-list address is the subject itself, by its hash.
        Assertions.assertThat(this.count(SakuraTables.AUDIT_LOG,
                SakuraTables.AUDIT_LOG.SUBJECT_TYPE.eq(SubjectType.ADDRESS_HASH)
                        .and(SakuraTables.AUDIT_LOG.SUBJECT_ID.eq(this.hasher.hex(this.allowed)))
                        .and(SakuraTables.AUDIT_LOG.ACTION.in(AuditAction.ALLOW,
                                AuditAction.DISALLOW))))
                .isEqualTo(2);
    }

    @Test
    void listsResolveTokensForTheViewer() {
        this.seed();

        final String full = this.output(this.auditor(Permissions.VIEW_IPS), "sb audit");
        Assertions.assertThat(full).contains("BAN 1.2.3.4 ", "BAN 11.2.3.40 ",
                ALEX + "@198.51.100.61", "address 198.51.100.62", "198.51.100.61 →")
                .doesNotContain("addr:");

        final String masked = this.output(this.auditor(), "sb audit");
        Assertions.assertThat(masked).contains("BAN 1.2.*.* ", "BAN 11.2.*.* ",
                "address 198.51.*.*").doesNotContain("addr:", "1.2.3.4", "11.2.3.40",
                "198.51.100.61", "198.51.100.62", this.hasher.hex(this.allowed));
    }

    @Test
    void anErasedAddressShowsAsErasedAndLookalikesAreUntouched() {
        this.seed();

        this.run(this.console, "sb privacy erase " + STEVE);
        this.run(this.console, "sb privacy erase " + STEVE + " --confirm");

        final String shown = this.output(this.auditor(Permissions.VIEW_IPS), "sb audit");
        Assertions.assertThat(shown).contains("BAN erased address ", "BAN 11.2.3.40 ")
                .doesNotContain("BAN 1.2.3.4 ", "addr:");
        // The erase rewrote no audit text: the tokens are what they were.
        Assertions.assertThat(this.stored()).contains("BAN " + this.token(this.banned) + " ",
                "BAN " + this.token(this.lookalike) + " ");
    }

    @Test
    void theExportFileResolvesTokens() throws Exception {
        this.seed();

        this.run(this.console, "sb audit export");

        final Path file;
        try (Stream<Path> files = Files.list(this.dir.resolve("exports"))) {
            file = files.toList().getFirst();
        }
        final String text = Files.readString(file);
        Assertions.assertThat(text).contains("BAN 1.2.3.4 ", ALEX + "@198.51.100.61",
                "\"subject\": \"198.51.100.62\"").doesNotContain("addr:");
        Assertions.assertThat(JsonParser.parseString(text).getAsJsonObject()
                .getAsJsonArray("entries")).isNotEmpty();
    }

    @Test
    void infoShowsThePunishmentsChangesResolved() {
        this.seed();
        final long id = this.service.query(net.serlith.sakurabans.api.punish.PunishmentQuery
                .builder().victim(AddressVictim.of(this.banned)).build()).join().items()
                .getFirst().id();

        final String shown = this.output(this.auditor(Permissions.VIEW_IPS, Permissions.INFO),
                "sb info " + this.displayIds.display(id));

        Assertions.assertThat(shown).contains("BAN 1.2.3.4 ").doesNotContain("addr:");
    }

    @Test
    void editorItemsCarryNoAddressOrToken() {
        this.seed();

        final List<?> items = this.editor.recentChanges(EnumSet.allOf(EditorService.Section.class))
                .join();

        Assertions.assertThat(items.toString()).doesNotContain("addr:", "1.2.3.4",
                this.hasher.hex(this.allowed));
    }
}
