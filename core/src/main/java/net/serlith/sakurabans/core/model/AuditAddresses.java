package net.serlith.sakurabans.core.model;

import net.serlith.sakurabans.api.model.KnownAddress;

import java.net.InetAddress;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Audit values never hold an address as text (D46): a single address is written as a token,
 * {@code addr:} and the hex of its keyed hash, and a reader looks the hashes of the entries it
 * shows up in {@code sb_addresses} at once. An erase only nulls the plain text there, so the
 * audit log needs no rewriting. {@code known} maps the hashes that still have plain text.
 */
public record AuditAddresses(Map<String, InetAddress> known) {

    public static final AuditAddresses NONE = new AuditAddresses(Map.of());
    private static final String PREFIX = "addr:";
    private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern TOKEN = Pattern.compile(PREFIX + "(" + HASH.pattern() + ")");

    public AuditAddresses {
        known = Map.copyOf(known);
    }

    public static String token(final String hash) {
        return PREFIX + hash.toLowerCase(Locale.ROOT);
    }

    /** The hashes the entries refer to: their tokens, and the subjects that are addresses. */
    public static Set<String> hashes(final Collection<AuditEntry> entries) {
        final Set<String> hashes = new LinkedHashSet<>();
        for (final AuditEntry entry : entries) {
            if (addressSubject(entry)) {
                hashes.add(entry.subjectId());
            }
            if (entry.oldValue() != null) {
                collect(entry.oldValue(), hashes);
            }
            if (entry.newValue() != null) {
                collect(entry.newValue(), hashes);
            }
        }
        return hashes;
    }

    public static boolean addressSubject(final AuditEntry entry) {
        return entry.subjectType() == SubjectType.ADDRESS_HASH
                && HASH.matcher(entry.subjectId()).matches();
    }

    private static void collect(final String text, final Set<String> hashes) {
        final Matcher matcher = TOKEN.matcher(text);
        while (matcher.find()) {
            hashes.add(matcher.group(1));
        }
    }

    /** Each token of {@code text} replaced with what {@code hash} gives for its hash. */
    public static String replace(final String text, final UnaryOperator<String> hash) {
        final Matcher matcher = TOKEN.matcher(text);
        if (!matcher.find()) {
            return text;
        }
        final StringBuilder out = new StringBuilder();
        do {
            matcher.appendReplacement(out, Matcher.quoteReplacement(hash.apply(matcher.group(1))));
        } while (matcher.find());
        matcher.appendTail(out);
        return out.toString();
    }

    public KnownAddress address(final String hash) {
        final String lower = hash.toLowerCase(Locale.ROOT);
        return new SakuraKnownAddress(lower, this.known.get(lower));
    }

    /** {@code text} with each token replaced by how {@code render} shows its address. */
    public String resolve(final String text, final Function<KnownAddress, String> render) {
        final Map<String, String> shown = new HashMap<>();
        return replace(text, hash -> shown.computeIfAbsent(hash,
                found -> render.apply(this.address(found))));
    }
}
