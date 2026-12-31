package net.serlith.sakurabans.core.command;

import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.player.NameLookup;
import org.assertj.core.api.Assertions;
import org.incendo.cloud.suggestion.Suggestion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

/** Offline names in tab completion: from the cache, for those with the node. */
class OfflineNameSuggestionsTest extends CommandTest {

    private static final UUID STELLA = UUID.fromString("5d1c2b3a-4e5f-4a6b-8c7d-9e0f1a2b3c4d");

    private FakeCommandActor mod;

    @BeforeEach
    void fixture() {
        this.platform.join(STEVE, "Steve", this.home);
        this.names.put(STELLA, "Stella");
        this.mod = FakeCommandActor.player(MOD, "Mod", staffPermissions());
    }

    private List<String> suggest(final CommandActor actor, final String input) {
        return this.manager.suggestionFactory().suggestImmediately(actor, input).list()
                .stream().map(Suggestion::suggestion).toList();
    }

    @Test
    void theNodeAddsOfflineNames() {
        this.mod.grant(Permissions.SUGGEST_OFFLINE);

        Assertions.assertThat(this.suggest(this.mod, "ban Ste"))
                .containsExactlyInAnyOrder("Steve", "Stella");
    }

    @Test
    void withoutTheNodeOnlyOnlineNamesAreOffered() {
        Assertions.assertThat(this.suggest(this.mod, "ban Ste")).containsExactly("Steve");
    }

    @Test
    void theConsoleIsOfferedOfflineNames() {
        Assertions.assertThat(this.suggest(this.console, "ban Ste"))
                .containsExactlyInAnyOrder("Steve", "Stella");
    }

    @Test
    void theCacheIsFilledWithThePlayersSeenLast() {
        final UUID oscar = UUID.fromString("7a1b2c3d-4e5f-4a6b-9c8d-0e1f2a3b4c5d");
        this.known(oscar, "Oscar");
        Assertions.assertThat(this.suggest(this.console, "ban Osc")).isEmpty();

        new NameLookup(this.names, this.players).warmRecent().join();

        Assertions.assertThat(this.suggest(this.console, "ban Osc")).containsExactly("Oscar");
    }

    @Test
    void fillingKeepsTheNamesTheCacheHas() {
        this.known(STELLA, "OldStella");

        new NameLookup(this.names, this.players).warmRecent().join();

        Assertions.assertThat(this.names.name(STELLA)).contains("Stella");
    }
}
