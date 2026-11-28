package net.serlith.sakurabans.fidorial;

import fr.fidorial.event.EventBus;
import fr.fidorial.event.EventPriority;
import fr.fidorial.event.player.PlayerChatEvent;
import lombok.RequiredArgsConstructor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.serlith.sakurabans.core.enforce.ChatDecision;
import net.serlith.sakurabans.core.enforce.ChatGate;
import net.serlith.sakurabans.core.platform.OnlinePlayer;

@RequiredArgsConstructor
final class FidorialChatListener {

    private final ChatGate gate;
    private final FidorialPlatform platform;

    @SuppressWarnings("resource")
    void subscribe(final EventBus bus) {
        bus.subscribe(PlayerChatEvent.class, EventPriority.HIGHEST, this::onPlayerChat);
    }

    private void onPlayerChat(final PlayerChatEvent event) {
        final OnlinePlayer player = this.platform.online(event.player());
        final ChatDecision decision = this.gate.checkChat(player,
                PlainTextComponentSerializer.plainText().serialize(event.message()));
        switch (decision) {
            case ChatDecision.Allowed _ -> {}
            case ChatDecision.Denied denied -> {
                event.setCancelled(true);
                player.sendMessage(denied.message());
            }
            // Shadow mute: the sender alone still sees it.
            case ChatDecision.ShadowMuted _ -> {
                // TODO: No audiences to filter :(
                event.setCancelled(true);
                final String serialized = PlainTextComponentSerializer.plainText()
                        .serialize(event.message());
                player.sendMessage(this.gate.shadowEcho(player, serialized));
            }
        }
    }

    // TODO: No command event :(

}
