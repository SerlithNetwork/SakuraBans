package net.serlith.sakurabans.fidorial;

import fr.fidorial.entity.player.OfflinePlayer;
import fr.fidorial.plugin.PluginContext;
import lombok.RequiredArgsConstructor;
import net.serlith.sakurabans.core.platform.ProfileLookup;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@RequiredArgsConstructor
final class FidorialProfileLookup implements ProfileLookup {

    private final PluginContext ctx;

    @Override
    public CompletableFuture<Optional<UUID>> uuid(String name) {
        return this.ctx.server().players().offline().lookup(name)
                .thenApply(player -> player.map(OfflinePlayer::uuid));
    }

}
