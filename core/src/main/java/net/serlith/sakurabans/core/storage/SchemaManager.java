package net.serlith.sakurabans.core.storage;

import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.dbo.SbTable;
import net.serlith.sakurabans.core.storage.dbo.ScopeKind;
import net.serlith.sakurabans.core.util.BuildConstants;
import net.serlith.sakurabans.core.util.ReleaseChannel;
import org.jooq.*;
import org.jooq.exception.DataAccessException;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;

import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.*;

public final class SchemaManager {

    static final String VERSION_KEY = "schema_version";
    static final String CREATED_WITH_KEY = "created_with";
    /** "SakuraB" in ASCII: the key of PostgreSQL's advisory lock, one per database. */
    static final long LOCK_KEY = 0x53616B75726142L;
    static final int LOCK_TIMEOUT_SECONDS = 30;
    /** MySQL's lock names are one per server and at most 64 characters: 11 and a SHA-1. */
    private static final String LOCK_NAME = "concat('sakurabans-', sha1(database()))";

    private final SchemaUpdater updater;
    private final ComponentLogger logger;
    private final ReleaseChannel channel;

    public SchemaManager(final ComponentLogger logger, final ReleaseChannel channel) {
        this.updater = new SchemaUpdater();
        this.logger = logger;
        this.channel = channel;
    }

    /**
     * Servers that start together on one database prepare it one after the other: neither
     * {@code CREATE TABLE IF NOT EXISTS} nor the index check is safe against a concurrent one.
     */
    public void prepare(final DSLContext dsl, final @Nullable String schema) {
        // One connection: the lock belongs to the session that took it.
        dsl.connection(connection -> {
            final DSLContext session = DSL.using(connection, dsl.dialect(), dsl.settings());
            lock(session);
            try {
                this.prepareLocked(session, schema);
            } finally {
                this.unlock(session);
            }
        });
    }

    private static void lock(final DSLContext session) {
        switch (session.family()) {
            case POSTGRES -> session.fetch("select pg_advisory_lock({0})", DSL.inline(LOCK_KEY));
            case MYSQL, MARIADB -> {
                // 1: taken; 0: still held by another session after the timeout.
                final Object taken = session.fetchValue("select get_lock(" + LOCK_NAME
                        + ", {0})", DSL.inline(LOCK_TIMEOUT_SECONDS));
                if (!(taken instanceof Number number) || number.intValue() != 1) {
                    throw new StorageException("Another server has been setting up this"
                            + " database for over " + LOCK_TIMEOUT_SECONDS + " s (the schema"
                            + " lock wasn't released). Start again once it is done.");
                }
            }
            default -> {
                // H2 is one server's file.
            }
        }
    }

    private void unlock(final DSLContext session) {
        try {
            switch (session.family()) {
                case POSTGRES ->
                        session.fetch("select pg_advisory_unlock({0})", DSL.inline(LOCK_KEY));
                case MYSQL, MARIADB -> session.fetch("select release_lock(" + LOCK_NAME + ")");
                default -> {
                }
            }
        } catch (final DataAccessException e) {
            // The database drops the lock with the session; the failure that broke it is thrown.
            this.logger.warn("Couldn't release the schema lock: {}", e.getMessage());
        }
    }

    private void prepareLocked(final DSLContext dsl, final @Nullable String schema) {
        if (schema != null) {
            dsl.createSchemaIfNotExists(schema).execute();
        }
        createTable(dsl, SakuraTables.META).execute();

        final Optional<Integer> found = this.version(dsl);
        final int current = SakuraTables.SCHEMA_VERSION;
        if (found.isPresent() && found.get() > current) {
            throw new StorageException("The database was set up by a newer SakuraBans (schema"
                    + " version " + found.get() + "; this version knows up to " + current
                    + "). Update SakuraBans or use another database.");
        }
        if (found.isPresent() && found.get() < current && !this.channel.migratesSchema()) {
            throw new StorageException("The database was set up by an older SakuraBans (schema"
                    + " version " + found.get() + "; this build uses " + current + "). "
                    + this.channel.label() + " builds don't update a database: drop its"
                    + " SakuraBans tables (or use a new database) and start again.");
        }
        if (found.isPresent() && found.get() < current) {
            this.logger.info("Updating the database schema from version {} to {}", found.get(),
                    current);
            this.updater.update(dsl, found.get(), current);
        }

        for (final SbTable<?> table : SakuraTables.all()) {
            createTable(dsl, table).execute();
        }
        for (final SbTable<?> table : SakuraTables.all()) {
            this.createMissingIndexes(dsl, table, schema);
        }
        dsl.insertInto(SakuraTables.SCOPES)
                .set(SakuraTables.SCOPES.KIND, ScopeKind.GLOBAL)
                .set(SakuraTables.SCOPES.VALUE, "*")
                .onConflictDoNothing()
                .execute();
        if (found.isEmpty()) {
            dsl.insertInto(SakuraTables.META)
                    .set(SakuraTables.META.K, CREATED_WITH_KEY)
                    .set(SakuraTables.META.V, BuildConstants.VERSION)
                    .onConflictDoNothing()
                    .execute();
            this.logger.info("Created the database schema (version {})", current);
        }
        dsl.insertInto(SakuraTables.META)
                .set(SakuraTables.META.K, VERSION_KEY)
                .set(SakuraTables.META.V, String.valueOf(current))
                .onDuplicateKeyUpdate()
                .set(SakuraTables.META.V, String.valueOf(current))
                .execute();
    }

    Optional<Integer> version(final DSLContext dsl) {
        final String text = dsl.select(SakuraTables.META.V).from(SakuraTables.META)
                .where(SakuraTables.META.K.eq(VERSION_KEY))
                .fetchOne(SakuraTables.META.V);
        if (text == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(Integer.parseInt(text.strip()));
        } catch (final NumberFormatException e) {
            throw new StorageException("The database schema version is not a number: " + text, e);
        }
    }

    public static Query createTable(final DSLContext dsl, final SbTable<?> table) {
        final List<Constraint> constraints = new ArrayList<>();
        final UniqueKey<?> primaryKey = table.getPrimaryKey();
        if (primaryKey != null) {
            constraints.add(DSL.constraint(DSL.name(primaryKey.getName()))
                    .primaryKey(primaryKey.getFieldsArray()));
        }
        for (final UniqueKey<?> unique : table.getUniqueKeys()) {
            constraints.add(DSL.constraint(DSL.name(unique.getName()))
                    .unique(unique.getFieldsArray()));
        }
        for (final ForeignKey<?, ?> reference : table.getReferences()) {
            final ConstraintForeignKeyOnStep step = DSL.constraint(DSL.name(reference.getName()))
                    .foreignKey(reference.getFieldsArray())
                    .references(reference.getKey().getTable(), reference.getKeyFieldsArray());
            constraints.add(switch (reference.getDeleteRule()) {
                case CASCADE -> step.onDeleteCascade();
                case SET_NULL -> step.onDeleteSetNull();
                case null, default -> step;
            });
        }
        constraints.addAll(table.checks());
        return dsl.createTableIfNotExists(table).columns(table.fields()).constraints(constraints);
    }

    public static Query createIndex(final DSLContext dsl, final Index index) {
        return dsl.createIndex(DSL.name(index.getName()))
                .on(index.getTable(), index.getFields());
    }

    private void createMissingIndexes(final DSLContext dsl, final SbTable<?> table,
            final @Nullable String schema) {
        final List<Index> indexes = table.getIndexes();
        if (indexes.isEmpty()) {
            return;
        }
        final Set<String> existing = existingIndexes(dsl, table, schema);
        for (final Index index : indexes) {
            if (existing.contains(index.getName().toLowerCase(Locale.ROOT))) {
                continue;
            }
            try {
                createIndex(dsl, index).execute();
            } catch (final DataAccessException e) {
                // Another instance may have created it in the meantime.
                if (!existingIndexes(dsl, table, schema)
                        .contains(index.getName().toLowerCase(Locale.ROOT))) {
                    throw e;
                }
            }
        }
    }

    private static Set<String> existingIndexes(final DSLContext dsl, final SbTable<?> table,
            final @Nullable String schema) {
        return dsl.connectionResult(connection -> {
            final DatabaseMetaData metaData = connection.getMetaData();
            final String schemaName = schema != null ? schema : connection.getSchema();
            final Set<String> names = new HashSet<>();
            try (ResultSet rows = metaData.getIndexInfo(
                    connection.getCatalog(), schemaName, table.getName(), false, true)) {
                while (rows.next()) {
                    final String name = rows.getString("INDEX_NAME");
                    if (name != null) {
                        names.add(name.toLowerCase(Locale.ROOT));
                    }
                }
            }
            return names;
        });
    }
}
