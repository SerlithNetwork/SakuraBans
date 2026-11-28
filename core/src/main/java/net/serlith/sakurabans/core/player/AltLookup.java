package net.serlith.sakurabans.core.player;

import net.serlith.sakurabans.api.model.AddressStrictness;
import net.serlith.sakurabans.api.player.AltEntry;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@FunctionalInterface
public interface AltLookup {

    CompletableFuture<List<AltEntry>> alts(UUID uuid, AddressStrictness strictness);

}
