package net.serlith.sakurabans.core.permission;

import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

// Created with the core, which on Paper is before any plugin is loaded: LuckPerms is looked up
// on use, and only a missing API after start(), when every plugin is loaded, is final.
public final class LuckPermsBridge implements OfflinePermissions {

    private static final String PROVIDER = "net.luckperms.api.LuckPermsProvider";

    /** Finds LuckPerms. */
    @FunctionalInterface
    public interface Lookup {

        /**
         * Throws {@link ClassNotFoundException} when the API isn't on the class path and
         * {@link IllegalStateException} when LuckPerms is there but not enabled yet.
         */
        OfflinePermissions find() throws ClassNotFoundException;
    }

    private final Lookup lookup;
    private final ComponentLogger logger;
    private final AtomicBoolean warned = new AtomicBoolean();
    private volatile @Nullable OfflinePermissions found;
    private volatile boolean started;
    private volatile boolean absent;

    public LuckPermsBridge(final Lookup lookup, final ComponentLogger logger) {
        this.lookup = lookup;
        this.logger = logger;
    }

    public static LuckPermsBridge standard(final ComponentLogger logger) {
        return new LuckPermsBridge(() -> {
            Class.forName(PROVIDER, false, LuckPermsBridge.class.getClassLoader());
            return LuckPermsUsers.obtain();
        }, logger);
    }

    @Override
    public void started() {
        this.started = true;
        if (this.available()) {
            this.logger.info("LuckPerms found: permissions of offline players are available");
        } else if (this.absent) {
            this.logger.info("LuckPerms not found: permissions of offline players are unknown");
        }
    }

    private OfflinePermissions current() {
        final OfflinePermissions known = this.found;
        if (known != null) {
            return known;
        }
        if (this.absent) {
            return OfflinePermissions.NONE;
        }
        try {
            final OfflinePermissions looked = this.lookup.find();
            this.found = looked;
            return looked;
        } catch (final ClassNotFoundException | LinkageError e) {
            this.absent = this.started;
        } catch (final IllegalStateException e) {
            if (this.warned.compareAndSet(false, true)) {
                this.logger.warn("LuckPerms is installed but not enabled yet; offline permissions"
                        + " are unknown until it is");
            }
        }
        return OfflinePermissions.NONE;
    }

    @Override
    public boolean available() {
        return this.current().available();
    }

    @Override
    public CompletableFuture<Optional<Boolean>> has(final UUID uuid, final String node) {
        return this.current().has(uuid, node);
    }

    @Override
    public CompletableFuture<OptionalInt> weight(final UUID uuid) {
        return this.current().weight(uuid);
    }

}
