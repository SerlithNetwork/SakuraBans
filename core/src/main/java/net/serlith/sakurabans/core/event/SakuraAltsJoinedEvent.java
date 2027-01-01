package net.serlith.sakurabans.core.event;

import net.serlith.sakurabans.api.event.SakuraEvent;

import java.util.List;
import java.util.UUID;

/**
 * A player joined this server with alts staff are told of. Not part of the API: it carries
 * the staff notice to the webhook. {@code alts}: every alt's name, hidden ones included, cut
 * to the notice's limit; {@code count}: how many there are.
 */
public record SakuraAltsJoinedEvent(UUID uuid, String name, List<String> alts, int count)
        implements SakuraEvent {

    public SakuraAltsJoinedEvent {
        alts = List.copyOf(alts);
    }
}
