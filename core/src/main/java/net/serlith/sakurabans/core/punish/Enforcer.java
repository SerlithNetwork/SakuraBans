package net.serlith.sakurabans.core.punish;

import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.Visibility;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface Enforcer {

    CompletableFuture<Void> created(Punishment punishment);

    CompletableFuture<Void> ended(Punishment punishment);

    /** {@link #ended}, for a punishment staff revoked with this visibility. */
    CompletableFuture<Void> revoked(Punishment punishment, Visibility visibility);

    CompletableFuture<Void> kickedUnrecorded(UUID player, String reason);

    CompletableFuture<Void> changed(Punishment punishment, boolean rescoped);

}
