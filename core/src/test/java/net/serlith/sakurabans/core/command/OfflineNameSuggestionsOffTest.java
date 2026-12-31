package net.serlith.sakurabans.core.command;

import net.serlith.sakurabans.core.permission.Permissions;
import org.assertj.core.api.Assertions;
import org.incendo.cloud.suggestion.Suggestion;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

/** {@code commands.suggest-offline-players: false}: nobody is offered an offline name. */
class OfflineNameSuggestionsOffTest extends CommandTest {

    @Override
    protected String configYaml() {
        return "commands:\n  suggest-offline-players: false\n";
    }

    private List<String> suggest(final CommandActor actor, final String input) {
        return this.manager.suggestionFactory().suggestImmediately(actor, input).list()
                .stream().map(Suggestion::suggestion).toList();
    }

    @Test
    void onlyOnlineNamesAreOffered() {
        this.platform.join(STEVE, "Steve", this.home);
        this.names.put(UUID.fromString("5d1c2b3a-4e5f-4a6b-8c7d-9e0f1a2b3c4d"), "Stella");
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod", staffPermissions())
                .grant(Permissions.SUGGEST_OFFLINE);

        Assertions.assertThat(this.suggest(mod, "ban Ste")).containsExactly("Steve");
        Assertions.assertThat(this.suggest(this.console, "ban Ste")).containsExactly("Steve");
    }
}
