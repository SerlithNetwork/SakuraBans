package net.serlith.sakurabans.core.command.parser;

import net.serlith.sakurabans.core.command.SakuraCaptions;
import org.incendo.cloud.caption.CaptionVariable;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.exception.parsing.ParserException;
import org.incendo.cloud.parser.ArgumentParseResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The double quotes of Brigadier's {@code string()}, which is what clients are told a
 * {@link TokenParsers} argument is: unquoted it takes only {@code 0-9 A-Z a-z _ - . +}, in
 * quotes anything, with {@code \"} and {@code \\} as escapes. Cloud parses the raw line again, so
 * the quotes reach the parsers and are removed here. Cloud splits tokens at whitespace: a quoted
 * value can't contain a space.
 */
public final class QuotedTokens {

    private static final char QUOTE = '"';
    private static final char ESCAPE = '\\';

    private QuotedTokens() {
    }

    /**
     * A token without an opening quote is returned as it is. Empty when it opens a quote that
     * doesn't close exactly at its end: answer with {@link #failure}.
     */
    public static Optional<String> unquote(final String token) {
        if (token.isEmpty() || token.charAt(0) != QUOTE) {
            return Optional.of(token);
        }
        final StringBuilder value = new StringBuilder(token.length());
        for (int i = 1; i < token.length(); i++) {
            final char c = token.charAt(i);
            if (c == QUOTE) {
                return i == token.length() - 1 ? Optional.of(value.toString())
                        : Optional.empty();
            }
            if (c == ESCAPE && i + 1 < token.length() && escapable(token.charAt(i + 1))) {
                i++;
                value.append(token.charAt(i));
            } else {
                value.append(c);
            }
        }
        return Optional.empty();
    }

    public static <T> ArgumentParseResult<T> failure(final CommandContext<?> context,
            final String token) {
        return ArgumentParseResult.failure(new QuoteException(context, token));
    }

    /** What was typed of a value so far: an opening quote doesn't belong to it. */
    public static String typed(final String token) {
        if (token.isEmpty() || token.charAt(0) != QUOTE) {
            return token;
        }
        return unquote(token).orElseGet(() -> unquote(token + QUOTE).orElse(token.substring(1)));
    }

    public static String quote(final String value) {
        final StringBuilder quoted = new StringBuilder(value.length() + 2).append(QUOTE);
        for (int i = 0; i < value.length(); i++) {
            final char c = value.charAt(i);
            if (escapable(c)) {
                quoted.append(ESCAPE);
            }
            quoted.append(c);
        }
        return quoted.append(QUOTE).toString();
    }

    /** Whether {@code string()} takes the value without quotes. */
    public static boolean plain(final String value) {
        if (value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            final char c = value.charAt(i);
            final boolean allowed = c >= '0' && c <= '9' || c >= 'A' && c <= 'Z'
                    || c >= 'a' && c <= 'z' || c == '_' || c == '-' || c == '.' || c == '+';
            if (!allowed) {
                return false;
            }
        }
        return true;
    }

    /**
     * Suggestions for an argument of {@link TokenParsers}: in quotes when the client would
     * refuse the value without them, or when the sender opened a quote.
     */
    public static List<String> suggestions(final Iterable<String> values,
            final CommandInput input) {
        return suggestions(values, input, false);
    }

    private static List<String> suggestions(final Iterable<String> values,
            final CommandInput input, final boolean freeText) {
        final boolean opened = input.peekString().startsWith(String.valueOf(QUOTE));
        final List<String> suggestions = new ArrayList<>();
        for (final String value : values) {
            suggestions.add(opened || !freeText && !plain(value) ? quote(value) : value);
        }
        return suggestions;
    }

    /**
     * Suggestions for a flag value. Clients read everything from the first flag on as free
     * text, so nothing needs quotes there; they are added when the sender opened one.
     */
    public static List<String> flagSuggestions(final Iterable<String> values,
            final CommandInput input) {
        return suggestions(values, input, true);
    }

    /**
     * Where the token starting at {@code start} ends for a platform's Brigadier type: after the
     * closing quote of a quoted value, spaces inside included, as {@code string()} reads it, so
     * the line gets to Cloud, which refuses those spaces with {@link QuoteException}; otherwise
     * at the next space.
     */
    public static int end(final String line, final int start) {
        if (start < line.length() && line.charAt(start) == QUOTE) {
            for (int i = start + 1; i < line.length(); i++) {
                final char c = line.charAt(i);
                if (c == ESCAPE && i + 1 < line.length() && escapable(line.charAt(i + 1))) {
                    i++;
                } else if (c == QUOTE) {
                    if (i + 1 == line.length() || line.charAt(i + 1) == ' ') {
                        return i + 1;
                    }
                    break;
                }
            }
        }
        final int space = line.indexOf(' ', start);
        return space < 0 ? line.length() : space;
    }

    private static boolean escapable(final char c) {
        return c == QUOTE || c == ESCAPE;
    }

    public static final class QuoteException extends ParserException {

        QuoteException(final CommandContext<?> context, final String input) {
            super(QuotedTokens.class, context, SakuraCaptions.QUOTE,
                    CaptionVariable.of("input", input));
        }
    }
}
