package net.serlith.sakurabans.core.storage.repository;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.OverridePolicy;
import net.serlith.sakurabans.api.punish.PunishmentQuery.Applicability;
import net.serlith.sakurabans.core.storage.ContainerDatabase;
import net.serlith.sakurabans.core.storage.DatabaseTest;
import net.serlith.sakurabans.core.storage.TestDatabase;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import org.assertj.core.api.Assertions;
import org.jooq.DSLContext;
import org.jooq.ResultQuery;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.EnumSource;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;

/**
 * The login query ({@code LoginGate}) and the address reads must reach every table through an
 * index, on a database of about {@value #PLAYERS} players. PostgreSQL is asked with sequential
 * scans disabled, so any "Seq Scan" left means no index could serve that access; MariaDB and
 * MySQL must list a usable key for each table. The plans are printed for the step reports.
 */
@ParameterizedClass
@EnumSource(ContainerDatabase.class)
class LoginQueryPlanIT extends DatabaseTest {

    private static final int PLAYERS = 100_000;
    private static final int BATCH = 1_000;

    @Parameter
    private ContainerDatabase container;

    @Override
    protected TestDatabase database() {
        return this.container;
    }

    @Test
    void theLoginAndAddressQueriesUseIndexes() throws Exception {
        final UUID player = this.seed();
        final InetAddress address = address(7);
        final Applicability normal = Applicability.of(player, address, AddressStrictness.NORMAL);
        final Applicability strict = Applicability.of(player, address, AddressStrictness.STRICT);
        final List<Scope> scopes = List.of(GlobalScope.INSTANCE, ServerScope.of("lobby"));

        this.check("login (NORMAL)", dsl -> PunishmentRepository.activeApplicableQuery(dsl,
                PunishmentType.BAN, normal, scopes, this.now.get(), AltPolicy.NONE, this.hasher),
                "sb_active_punishments", "sb_victims");
        // STRICT adds the alt-linking subquery (sb_mine joined to sb_others on the hash).
        this.check("login (STRICT, alt linking)", dsl -> PunishmentRepository
                .activeApplicableQuery(dsl, PunishmentType.BAN, strict, scopes, this.now.get(),
                        AltPolicy.NONE, this.hasher), "sb_active_punishments", "sb_victims");
        this.check("/alts (links)", dsl -> PlayerRepository.linksQuery(dsl, player,
                AltPolicy.NONE, this.now.get()), "sb_others", "sb_shared_address");
        this.check("accountsAt", dsl -> PlayerRepository.accountsAtQuery(dsl,
                this.hasher.hash(address)), "sb_player_addresses", "sb_last_address");
        this.check("/iphistory (addresses)", dsl -> PlayerRepository.addressesQuery(dsl, player),
                "sb_player_addresses", "sb_addresses");
    }

    private void check(final String name, final Function<DSLContext, ResultQuery<?>> query,
            final String... tables) {
        final String sql = this.read(dsl -> dsl.renderInlined(query.apply(dsl)));
        final List<String> plan = this.read(dsl -> dsl.connectionResult(connection ->
                this.container == ContainerDatabase.POSTGRESQL
                        ? postgresPlan(connection, sql)
                        : mysqlPlan(connection, sql)));
        System.out.println("PLAN " + this.container + " " + name + "\n  "
                + String.join("\n  ", plan));
        Assertions.assertThat(String.join("\n", plan)).as(name + ": the plan reaches the tables")
                .contains(tables);
        Assertions.assertThat(plan).as(name + ": " + sql)
                .noneMatch(line -> line.startsWith("PROBLEM"));
    }

    /**
     * {@value #PLAYERS} players with one or two addresses each (batch inserts), then 200 bans
     * through the repository, so the planner has real tables to choose between.
     */
    private UUID seed() {
        this.storage.write(configuration -> {
            final DSLContext dsl = configuration.dsl();
            final Instant at = this.now.get();
            for (int from = 0; from < PLAYERS; from += BATCH) {
                final var addresses = dsl.insertInto(SakuraTables.ADDRESSES,
                        SakuraTables.ADDRESSES.HASH, SakuraTables.ADDRESSES.ADDRESS,
                        SakuraTables.ADDRESSES.FIRST_SEEN);
                final var players = dsl.insertInto(SakuraTables.PLAYERS,
                        SakuraTables.PLAYERS.UUID, SakuraTables.PLAYERS.LAST_NAME,
                        SakuraTables.PLAYERS.LAST_NAME_LOWER, SakuraTables.PLAYERS.FIRST_SEEN,
                        SakuraTables.PLAYERS.LAST_SEEN, SakuraTables.PLAYERS.LAST_ADDRESS_HASH);
                final var known = dsl.insertInto(SakuraTables.PLAYER_ADDRESSES,
                        SakuraTables.PLAYER_ADDRESSES.UUID,
                        SakuraTables.PLAYER_ADDRESSES.ADDRESS_HASH,
                        SakuraTables.PLAYER_ADDRESSES.FIRST_SEEN,
                        SakuraTables.PLAYER_ADDRESSES.LAST_SEEN,
                        SakuraTables.PLAYER_ADDRESSES.LAST_SERVER);
                for (int i = from; i < from + BATCH; i++) {
                    final UUID uuid = new UUID(0x5eed_0000_0000_0000L, i);
                    // Every address is shared by two accounts; every tenth account has two.
                    final InetAddress own = bulkAddress(i / 2);
                    final byte[] hash = this.hasher.hash(own);
                    if (i % 2 == 0) {
                        addresses.values(hash, own, at);
                    }
                    players.values(uuid, "s" + i, "s" + i, at, at, hash);
                    known.values(uuid, hash, at, at, "lobby");
                    if (i % 10 == 0) {
                        known.values(uuid, this.hasher.hash(bulkAddress(PLAYERS + i)), at, at,
                                "lobby");
                        addresses.values(this.hasher.hash(bulkAddress(PLAYERS + i)),
                                bulkAddress(PLAYERS + i), at);
                    }
                }
                addresses.execute();
                players.execute();
                known.execute();
            }
            return null;
        }).join();

        final PlayerRepository players = new PlayerRepository(this.storage, this.hasher);
        final PunishmentRepository punishments = new PunishmentRepository(this.storage, this.hasher,
                new PunishmentMapper(Long::toString));
        final Actor console = Actor.of(ConsoleOperator.INSTANCE, "console");
        UUID last = null;
        for (int i = 0; i < 200; i++) {
            final UUID uuid = UUID.randomUUID();
            last = uuid;
            players.recordConnection(uuid, "p" + i, this.now.get(), address(i % 50), null)
                    .join();
            final Victim victim = i % 3 == 0 ? AddressVictim.of(address(i % 50))
                    : PlayerVictim.of(uuid);
            punishments.insert(new NewPunishment(PunishmentType.BAN, false,
                    victim, i % 2 == 0 ? GlobalScope.INSTANCE : ServerScope.of("lobby"), "",
                    console, this.now.get(), null, null, Visibility.NORMAL, null, null,
                    List.of(), null), OverridePolicy.REPLACE).join();
        }
        return last;
    }

    /** 10.x.y.z, distinct for every {@code i} below 2^24. */
    private static InetAddress bulkAddress(final int i) {
        try {
            return InetAddress.getByAddress(new byte[] {10, (byte) (i >>> 16), (byte) (i >>> 8),
                    (byte) i});
        } catch (final UnknownHostException e) {
            throw new IllegalStateException(e);
        }
    }

    private static InetAddress address(final int i) {
        try {
            return InetAddress.getByAddress(new byte[] {(byte) 198, 51, 100, (byte) i});
        } catch (final UnknownHostException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Every plan line; lines that read a table without an index start with "PROBLEM". */
    private static List<String> postgresPlan(final Connection connection, final String sql)
            throws SQLException {
        final List<String> lines = new ArrayList<>();
        try (Statement statement = connection.createStatement()) {
            statement.execute("ANALYZE");
            statement.execute("SET enable_seqscan = off");
            try (ResultSet plan = statement.executeQuery("EXPLAIN " + sql)) {
                while (plan.next()) {
                    final String line = plan.getString(1).strip();
                    lines.add(line.contains("Seq Scan") ? "PROBLEM " + line : line);
                }
            } finally {
                statement.execute("RESET enable_seqscan");
            }
        }
        return lines;
    }

    private static List<String> mysqlPlan(final Connection connection, final String sql)
            throws SQLException {
        final List<String> lines = new ArrayList<>();
        try (Statement statement = connection.createStatement();
                ResultSet plan = statement.executeQuery("EXPLAIN " + sql)) {
            while (plan.next()) {
                final String table = String.valueOf(plan.getString("table"));
                final String line = table + " type=" + plan.getString("type") + " keys="
                        + plan.getString("possible_keys");
                final boolean ours = table.toLowerCase(Locale.ROOT).startsWith("sb_");
                lines.add(ours && plan.getString("possible_keys") == null
                        ? "PROBLEM " + line : line);
            }
        }
        return lines;
    }
}
