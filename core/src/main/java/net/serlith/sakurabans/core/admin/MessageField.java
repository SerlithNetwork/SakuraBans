package net.serlith.sakurabans.core.admin;

import java.util.List;

/** {@code fallbacks}: the keys an optional key reads as while nothing defines it, in order. */
public record MessageField(String key, List<String> placeholders, String defaultText,
        String description, List<String> fallbacks) {

    public MessageField {
        placeholders = List.copyOf(placeholders);
        fallbacks = List.copyOf(fallbacks);
    }
}
