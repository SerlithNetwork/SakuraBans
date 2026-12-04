package net.serlith.sakurabans.core.importer;

import com.google.common.base.Preconditions;
import net.serlith.sakurabans.api.model.*;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.time.Instant;

public record ImportedPunishment(
        PunishmentType type,
        Victim victim,
        Operator operator,
        Instant createdAt,
        @Nullable Instant expiresAt,
        Scope scope,
        String reason,
        Visibility visibility,
        boolean shadow,
        @Nullable String originServer,
        @Nullable End end,
        String externalId,
        @Nullable InetAddress issuedAddress) {

    public static final int MAX_EXTERNAL_ID = 128;

    /** Without a punishment-time address (only LiteBans keeps one). */
    public ImportedPunishment(final PunishmentType type, final Victim victim,
            final Operator operator, final Instant createdAt, final @Nullable Instant expiresAt,
            final Scope scope, final String reason, final Visibility visibility,
            final boolean shadow, final @Nullable String originServer, final @Nullable End end,
            final String externalId) {
        this(type, victim, operator, createdAt, expiresAt, scope, reason, visibility, shadow,
                originServer, end, externalId, null);
    }

    public ImportedPunishment {
        Preconditions.checkNotNull(type, "type");
        Preconditions.checkNotNull(victim, "victim");
        Preconditions.checkNotNull(operator, "operator");
        Preconditions.checkNotNull(createdAt, "createdAt");
        Preconditions.checkNotNull(scope, "scope");
        Preconditions.checkNotNull(reason, "reason");
        Preconditions.checkNotNull(visibility, "visibility");
        Preconditions.checkNotNull(externalId, "externalId");
    }

    /** How it ended; a revocation without an operator is attributed to an unknown revoker. */
    public record End(EndKind kind, Instant at, @Nullable Operator operator,
            @Nullable String reason) {

        public End {
            Preconditions.checkNotNull(kind, "kind");
            Preconditions.checkNotNull(at, "at");
        }
    }
}
