package net.serlith.sakurabans.core.util;

import net.serlith.sakurabans.api.model.Lengths;

import java.util.Locale;
import java.util.regex.Pattern;

public final class Strings {

    // What a vanilla server lets join (StringUtil.isValidPlayerName): 1-16 printable ASCII
    // characters other than the space. Mojang's own accounts only have letters, digits and
    // '_', but an offline-mode server takes the rest.
    private static final Pattern JAVA_NAME = Pattern.compile("[\\x21-\\x7E]+");
    public static final int VANILLA_NAME_LENGTH = 16;
    private static final Pattern BEDROCK_NAME = Pattern.compile("[A-Za-z0-9_]{1,31}");

    private Strings() {
    }

    public static String lower(final String text) {
        return text.toLowerCase(Locale.ROOT);
    }

    public static String truncate(final String text, final int maxLength) {
        if (maxLength < 0) {
            throw new IllegalArgumentException("maxLength must not be negative: " + maxLength);
        }
        if (text.length() <= maxLength) {
            return text;
        }
        final int end = maxLength > 0 && Character.isHighSurrogate(text.charAt(maxLength - 1))
                ? maxLength - 1
                : maxLength;
        return text.substring(0, end);
    }

    public static boolean isValidPlayerName(final String name) {
        return isValidPlayerName(name, VANILLA_NAME_LENGTH);
    }

    /** {@code maxLength}: {@code players.max-name-length}. */
    public static boolean isValidPlayerName(final String name, final int maxLength) {
        return name.length() <= maxLength && JAVA_NAME.matcher(name).matches();
    }

    public static boolean isValidPlayerName(final String name, final String floodgatePrefix) {
        if (isValidPlayerName(name)) {
            return true;
        }
        return !floodgatePrefix.isEmpty()
                && name.startsWith(floodgatePrefix)
                && name.length() <= Lengths.MAX_PLAYER_NAME
                && BEDROCK_NAME.matcher(name.substring(floodgatePrefix.length())).matches();
    }

}
