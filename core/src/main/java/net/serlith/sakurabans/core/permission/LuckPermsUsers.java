package net.serlith.sakurabans.core.permission;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

// The only class that touches LuckPerms types: it is loaded once LuckPermsBridge has seen the
// API on the class path.
final class LuckPermsUsers implements OfflinePermissions {

    private final LuckPerms luckPerms;

    private LuckPermsUsers(final LuckPerms luckPerms) {
        this.luckPerms = luckPerms;
    }

    /** Throws {@link IllegalStateException} while LuckPerms is installed but not enabled. */
    static LuckPermsUsers obtain() {
        return new LuckPermsUsers(LuckPermsProvider.get());
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public CompletableFuture<Optional<Boolean>> has(final UUID uuid, final String node) {
        return this.luckPerms.getUserManager().loadUser(uuid).thenApply(user -> Optional.of(
                user.getCachedData().getPermissionData().checkPermission(node).asBoolean()));
    }

    @Override
    public CompletableFuture<OptionalInt> weight(final UUID uuid) {
        return this.luckPerms.getUserManager().loadUser(uuid).thenApply(this::weightOf);
    }

    private OptionalInt weightOf(final User user) {
        return user.getInheritedGroups(user.getQueryOptions()).stream()
                .map(Group::getWeight)
                .filter(OptionalInt::isPresent)
                .mapToInt(OptionalInt::getAsInt)
                .max();
    }

}
