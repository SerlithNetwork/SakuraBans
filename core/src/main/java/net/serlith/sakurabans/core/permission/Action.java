package net.serlith.sakurabans.core.permission;

import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.model.Scope;
import org.jspecify.annotations.Nullable;

public sealed interface Action {

    /**
     * {@code requiredTemplate}: the preset's name when it has {@code permission-required}, so
     * its node {@code sakurabans.template.<name>} is needed too; null otherwise.
     * {@code temporary}: asked with a duration, so a ban or a mute may be made with
     * {@code sakurabans.<type>.temporary} alone.
     * {@code scopeFromTemplate}: the scope is the one its template fixes, not one the actor
     * gave, so no scope node is needed.
     */
    record Punish(PunishmentType type, @Nullable Scope scope, @Nullable String requiredTemplate,
            boolean temporary, boolean scopeFromTemplate) implements Action {

        public Punish(final PunishmentType type, final @Nullable Scope scope,
                final @Nullable String requiredTemplate, final boolean temporary) {
            this(type, scope, requiredTemplate, temporary, false);
        }

        public Punish(final PunishmentType type, final @Nullable Scope scope) {
            this(type, scope, null, false, false);
        }
    }

    /** A ladder needs {@code sakurabans.punish}, not the permission of its step's type. */
    record ApplyLadder(String ladder, boolean permissionRequired, @Nullable Scope scope,
            boolean scopeFromTemplate) implements Action {

        public ApplyLadder(final String ladder, final boolean permissionRequired,
                final @Nullable Scope scope) {
            this(ladder, permissionRequired, scope, false);
        }
    }

    record ChangePunishment(Operation operation, long id) implements Action {

        public enum Operation {
            REVOKE,
            EDIT,
            VOID,
            EXPUNGE,
            EVIDENCE
        }
    }

    record Manage(Area area) implements Action {

        public enum Area {
            TEMPLATES,
            SETTINGS,
            MESSAGES,
            ROLLBACK
        }
    }
}
