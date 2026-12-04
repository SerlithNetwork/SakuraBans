package net.serlith.sakurabans.core.storage.repository;

import net.serlith.sakurabans.api.model.Actor;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.core.model.AuditAction;
import net.serlith.sakurabans.core.model.AuditAddresses;
import net.serlith.sakurabans.core.model.AuditEntry;
import net.serlith.sakurabans.core.model.SakuraPlayerData;
import net.serlith.sakurabans.core.model.SubjectType;
import net.serlith.sakurabans.core.storage.StorageService;
import net.serlith.sakurabans.core.storage.dbo.OperatorKind;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.dbo.VictimKind;
import net.serlith.sakurabans.core.storage.dbo.tables.SbAddresses;
import net.serlith.sakurabans.core.storage.dbo.tables.SbAuditLog;
import net.serlith.sakurabans.core.storage.dbo.tables.SbPlayerAddresses;
import net.serlith.sakurabans.core.storage.dbo.tables.SbPlayers;
import net.serlith.sakurabans.core.storage.dbo.tables.SbPunishments;
import net.serlith.sakurabans.core.storage.dbo.tables.SbVictims;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class PlayerDataRepository {

    public static final String ERASED = "erased";

    private final StorageService storage;
    private final PunishmentMapper mapper;

    public PlayerDataRepository(final StorageService storage, final PunishmentMapper mapper) {
        this.storage = storage;
        this.mapper = mapper;
    }

    public record Export(List<Punishment> received, List<Punishment> issued,
            List<AuditEntry> audit) {

        public Export {
            received = List.copyOf(received);
            issued = List.copyOf(issued);
            audit = List.copyOf(audit);
        }
    }

    public CompletableFuture<Export> export(final UUID uuid) {
        final SbPunishments p = SakuraTables.PUNISHMENTS;
        final SbAuditLog log = SakuraTables.AUDIT_LOG;
        return this.storage.read(dsl -> {
            final List<AuditEntry> audit = dsl.selectFrom(log)
                    .where(log.ACTOR_UUID.eq(uuid).or(log.SUBJECT_TYPE.eq(SubjectType.PLAYER)
                            .and(log.SUBJECT_ID.eq(uuid.toString()))))
                    .orderBy(log.ID.asc())
                    .fetch(AuditRepository::entry);
            return new Export(
                    this.mapper.map(dsl, PunishmentMapper.select(dsl)
                            .where(naming(uuid))
                            .orderBy(p.ID.asc()).fetch()),
                    this.mapper.map(dsl, PunishmentMapper.select(dsl)
                            .where(p.OPERATOR_KIND.eq(OperatorKind.PLAYER))
                            .and(p.OPERATOR_UUID.eq(uuid))
                            .orderBy(p.ID.asc()).fetch()),
                    resolved(dsl, audit));
        });
    }

    /** The entries with each address token as the address, or {@code erased} without one. */
    private static List<AuditEntry> resolved(final DSLContext dsl,
            final List<AuditEntry> entries) {
        final AuditAddresses addresses = new AuditAddresses(
                AddressRepository.plaintext(dsl, AuditAddresses.hashes(entries)));
        return entries.stream().map(entry -> new AuditEntry(entry.id(), entry.at(),
                entry.actor(), entry.action(), entry.subjectType(), entry.subjectId(),
                resolve(addresses, entry.oldValue()), resolve(addresses, entry.newValue())))
                .toList();
    }

    private static @Nullable String resolve(final AuditAddresses addresses,
            final @Nullable String value) {
        return value == null ? null : addresses.resolve(value, address -> address.address()
                .map(InetAddress::getHostAddress).orElse(ERASED));
    }

    /**
     * Erases the account's personal data (D46): the plain text of its addresses goes, the links
     * stay. Its addresses are its history, its last address, its composite victims, the
     * addresses it had when punished and those {@code /sb unlink} took off it (its
     * {@code FORGET_ADDRESS} audit entries name them); they are redacted in
     * {@code sb_addresses} for everyone, also where another account shares them (the other
     * account sees an erased address until someone connects from it again, which stores it
     * again). The history rows, {@code last_address_hash}, victims, issued addresses and
     * allow-list entries keep their hashes, so bans and alt detection work as before. The
     * profile row stays with its name removed: deleting it would cascade to the history
     * ({@code player_addresses_player_fk}).
     */
    public CompletableFuture<SakuraPlayerData.Erase> erase(final UUID uuid, final Actor actor,
            final Instant at) {
        return this.storage.writeRetryingConflicts(configuration -> {
            final DSLContext dsl = configuration.dsl();
            final SbPunishments p = SakuraTables.PUNISHMENTS;
            final SbVictims victims = SakuraTables.VICTIMS;
            final SbPlayerAddresses known = SakuraTables.PLAYER_ADDRESSES;
            final SbPlayers players = SakuraTables.PLAYERS;
            final SbAddresses a = SakuraTables.ADDRESSES;

            final SbAuditLog log = SakuraTables.AUDIT_LOG;
            // Addresses /sb unlink took off the account are still named by its audit entries.
            final HexFormat hex = HexFormat.of();
            final List<byte[]> unlinked = AuditAddresses.hashes(dsl.selectFrom(log)
                            .where(log.SUBJECT_TYPE.eq(SubjectType.PLAYER))
                            .and(log.SUBJECT_ID.eq(uuid.toString()))
                            .and(log.ACTION.eq(AuditAction.FORGET_ADDRESS))
                            .fetch(AuditRepository::entry))
                    .stream().map(hex::parseHex).toList();
            final Condition own = a.HASH.in(DSL.select(known.ADDRESS_HASH).from(known)
                    .where(known.UUID.eq(uuid))
                    .union(DSL.select(players.LAST_ADDRESS_HASH).from(players)
                            .where(players.UUID.eq(uuid))
                            .and(players.LAST_ADDRESS_HASH.isNotNull()))
                    .union(DSL.select(victims.ADDRESS_HASH).from(victims)
                            .where(victims.UUID.eq(uuid))
                            .and(victims.KIND.eq(VictimKind.COMPOSITE)))
                    .union(DSL.select(p.ISSUED_ADDRESS_HASH).from(p)
                            .where(naming(uuid))
                            .and(p.ISSUED_ADDRESS_HASH.isNotNull())));
            final long redactedAddresses = dsl.update(a)
                    .setNull(a.ADDRESS)
                    .where(a.ADDRESS.isNotNull())
                    .and(unlinked.isEmpty() ? own : own.or(a.HASH.in(unlinked)))
                    .execute();

            final List<Long> naming = dsl.select(p.ID).from(p)
                    .where(naming(uuid)).fetch(p.ID);
            final long evidence = naming.isEmpty() ? 0
                    : dsl.deleteFrom(SakuraTables.PUNISHMENT_EVIDENCE)
                            .where(SakuraTables.PUNISHMENT_EVIDENCE.PUNISHMENT_ID.in(naming))
                            .execute();
            final long names = dsl.deleteFrom(SakuraTables.PLAYER_NAMES)
                    .where(SakuraTables.PLAYER_NAMES.UUID.eq(uuid)).execute();
            // An empty lower-case name matches no lookup by name; the next join sets both again.
            dsl.update(players)
                    .set(players.LAST_NAME, ERASED)
                    .set(players.LAST_NAME_LOWER, "")
                    .where(players.UUID.eq(uuid))
                    .execute();
            dsl.deleteFrom(SakuraTables.EDITOR_SESSIONS)
                    .where(SakuraTables.EDITOR_SESSIONS.CREATOR_UUID.eq(uuid)).execute();

            final long redacted = redactNames(dsl, uuid);
            final SakuraPlayerData.Erase erased = new SakuraPlayerData.Erase(uuid, names,
                    redactedAddresses, evidence, naming.size(), redacted);
            AuditRepository.append(dsl, at, actor, AuditAction.ERASE, SubjectType.PLAYER,
                    uuid.toString(), null, erased.summary());
            redact(dsl, log, log.ACTOR_KIND, log.ACTOR_UUID, log.ACTOR_NAME, uuid);
            return erased;
        });
    }

    private static long redactNames(final DSLContext dsl, final UUID uuid) {
        final SbPunishments p = SakuraTables.PUNISHMENTS;
        final var evidence = SakuraTables.PUNISHMENT_EVIDENCE;
        final var players = SakuraTables.ALLOWED_PLAYERS;
        final var addresses = SakuraTables.ALLOWED_ADDRESSES;
        final var lockdowns = SakuraTables.LOCKDOWNS;
        final var uses = SakuraTables.TEMPLATE_USES;
        final SbAuditLog log = SakuraTables.AUDIT_LOG;
        return redact(dsl, p, p.OPERATOR_KIND, p.OPERATOR_UUID, p.OPERATOR_NAME, uuid)
                + redact(dsl, uses, uses.OPERATOR_KIND, uses.OPERATOR_UUID, uses.OPERATOR_NAME,
                        uuid)
                + redact(dsl, p, p.REVOKER_KIND, p.REVOKER_UUID, p.REVOKER_NAME, uuid)
                + redact(dsl, p, p.VOIDER_KIND, p.VOIDER_UUID, p.VOIDER_NAME, uuid)
                + redact(dsl, evidence, evidence.ADDED_BY_KIND, evidence.ADDED_BY_UUID,
                        evidence.ADDED_BY_NAME, uuid)
                + redact(dsl, players, players.ADDED_BY_KIND, players.ADDED_BY_UUID,
                        players.ADDED_BY_NAME, uuid)
                + redact(dsl, addresses, addresses.ADDED_BY_KIND, addresses.ADDED_BY_UUID,
                        addresses.ADDED_BY_NAME, uuid)
                + redact(dsl, lockdowns, lockdowns.STARTED_BY_KIND, lockdowns.STARTED_BY_UUID,
                        lockdowns.STARTED_BY_NAME, uuid)
                + redact(dsl, log, log.ACTOR_KIND, log.ACTOR_UUID, log.ACTOR_NAME, uuid);
    }

    private static long redact(final DSLContext dsl, final Table<?> table,
            final Field<OperatorKind> kind, final Field<UUID> uuid, final Field<String> name,
            final UUID account) {
        return dsl.update(table)
                .set(name, ERASED)
                .where(kind.eq(OperatorKind.PLAYER))
                .and(uuid.eq(account))
                .and(name.ne(ERASED))
                .execute();
    }

    private static Condition naming(final UUID uuid) {
        final SbPunishments p = SakuraTables.PUNISHMENTS;
        return p.VICTIM_ID.in(DSL.select(SakuraTables.VICTIMS.ID).from(SakuraTables.VICTIMS)
                .where(SakuraTables.VICTIMS.UUID.eq(uuid))
                .and(SakuraTables.VICTIMS.KIND.in(VictimKind.PLAYER, VictimKind.COMPOSITE)));
    }

}
