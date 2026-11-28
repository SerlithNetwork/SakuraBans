package net.serlith.sakurabans.fidorial;

import fr.fidorial.event.EventBus;
import fr.fidorial.event.EventPriority;
import fr.fidorial.event.player.PlayerJoinEvent;
import fr.fidorial.event.player.PlayerLoginAttemptEvent;
import fr.fidorial.event.player.PlayerQuitEvent;
import lombok.RequiredArgsConstructor;
import net.kyori.adventure.text.Component;
import net.serlith.sakurabans.core.enforce.LoginDecision;
import net.serlith.sakurabans.core.enforce.LoginGate;
import net.serlith.sakurabans.core.model.LoginAttempt;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@RequiredArgsConstructor
final class FidorialLoginListener {

    private final LoginGate gate;
    private final Map<UUID, Component> notices = new ConcurrentHashMap<>();

    @SuppressWarnings("resource")
    void subscribe(final EventBus bus) {
        bus.subscribe(PlayerLoginAttemptEvent.class,
                EventPriority.NORMAL, this::onPlayerLoginAttempt);
        bus.subscribe(PlayerJoinEvent.class, EventPriority.MONITOR, this::onPlayerJoin);
        bus.subscribe(PlayerQuitEvent.class, EventPriority.MONITOR, this::onPlayerQuit);
    }

    void onPlayerLoginAttempt(final PlayerLoginAttemptEvent event) {
        if (event.refusal().isPresent()) { // yuck
            return;
        }

        final InetAddress address;
        try {
            address = InetAddress.getByName(event.address()); // yuck
        } catch (final UnknownHostException exception) {
            throw new IllegalStateException(exception);
        }

        final LoginDecision decision = this.gate.check(new LoginAttempt(event.profile().uuid(),
                event.profile().name(), address, null)).join();
        if (decision instanceof LoginDecision.Denied denied) {
            event.refuse(denied.screen());
        } else if (decision instanceof LoginDecision.Allowed allowed) {
            // login-check: false let a banned player in: told once they have joined.
            allowed.notice().ifPresent(notice -> this.notices.put(event.profile().uuid(), notice));
        }
    }

    void onPlayerJoin(final PlayerJoinEvent event) {
        final Component notice = this.notices.remove(event.player().uuid());
        if (notice != null) {
            event.player().sendMessage(notice);
        }
        this.gate.joined(event.player().uuid());
    }

    void onPlayerQuit(final PlayerQuitEvent event) {
        this.notices.remove(event.player().uuid());
        this.gate.quit(event.player().uuid());
    }

}
