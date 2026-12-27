package net.serlith.sakurabans.core.message;

import com.google.common.base.Preconditions;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.Context;
import net.kyori.adventure.text.minimessage.ParsingException;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.ArgumentQueue;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.minimessage.tag.standard.StandardTags;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * What a message reads like right now, so that tests name the message and its values and never
 * its wording. A placeholder without a value stands for any text.
 */
public final class MessageTexts {

    // A private-use character: no message and no value holds it.
    private static final String ANY = "";

    private final MessageService messages;

    public MessageTexts(final MessageService messages) {
        this.messages = messages;
    }

    /** A plain text that is this message, whole, with these placeholder values. */
    public Predicate<String> of(final MessageKey key, final Object... namesAndValues) {
        return this.of(this.messages.defaultLocale(), key, namesAndValues);
    }

    public Predicate<String> of(final Locale locale, final MessageKey key,
            final Object... namesAndValues) {
        return this.predicate(locale, key, true, namesAndValues);
    }

    /**
     * A plain text that holds this message: for a message that is shown inside another one, as
     * the value of a placeholder or behind the prefix a caption gets.
     */
    public Predicate<String> part(final MessageKey key, final Object... namesAndValues) {
        return this.predicate(this.messages.defaultLocale(), key, false, namesAndValues);
    }

    private Predicate<String> predicate(final Locale locale, final MessageKey key,
            final boolean whole, final Object... namesAndValues) {
        final Pattern pattern = this.pattern(locale, key, namesAndValues);
        return new Predicate<>() {
            @Override
            public boolean test(final String text) {
                return whole ? pattern.matcher(text).matches() : pattern.matcher(text).find();
            }

            @Override
            public String toString() {
                return key.key() + " " + List.of(namesAndValues);
            }
        };
    }

    /** The message as plain text, every placeholder given: the value of another's placeholder. */
    public String text(final MessageKey key, final Object... namesAndValues) {
        final String expected = this.expected(this.messages.defaultLocale(), key,
                namesAndValues);
        if (expected.contains(ANY)) {
            throw new AssertionError(key.key() + " has placeholders without a value");
        }
        return expected;
    }

    public Predicate<Component> component(final MessageKey key, final Object... namesAndValues) {
        final Predicate<String> text = this.of(key, namesAndValues);
        return component -> text.test(PlainTextComponentSerializer.plainText().serialize(component));
    }

    Pattern pattern(final Locale locale, final MessageKey key, final Object... namesAndValues) {
        final StringBuilder regex = new StringBuilder();
        for (final String part : this.expected(locale, key, namesAndValues).split(ANY, -1)) {
            regex.append(regex.isEmpty() ? "" : ".*").append(Pattern.quote(part));
        }
        return Pattern.compile(regex.toString(), Pattern.DOTALL);
    }

    /** The plain text, with {@link #ANY} where a placeholder has no value. */
    private String expected(final Locale locale, final MessageKey key,
            final Object... namesAndValues) {
        Preconditions.checkArgument(namesAndValues.length % 2 == 0, "a name without a value");
        final String raw = this.messages.find(key.key(), locale).orElseThrow(
                () -> new AssertionError("no text for " + key.key()));
        final Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            final String name = String.valueOf(namesAndValues[i]);
            if (!Pattern.compile("</?" + Pattern.quote(name) + "[:>/]").matcher(raw).find()) {
                throw new AssertionError(key.key() + " has no <" + name + ">: " + raw);
            }
            values.put(name, String.valueOf(namesAndValues[i + 1]));
        }
        final List<TagResolver> resolvers = new ArrayList<>();
        values.forEach((name, value) -> resolvers.add(Placeholder.unparsed(name, value)));
        resolvers.add(new AnyText(values));
        final String expected = PlainTextComponentSerializer.plainText().serialize(
                this.messages.renderText(raw, locale, resolvers.toArray(TagResolver[]::new)));
        final String prefix = PlainTextComponentSerializer.plainText().serialize(
                this.messages.renderText("<prefix>", locale));
        final String own = expected.startsWith(prefix) ? expected.substring(prefix.length())
                : expected;
        if (values.isEmpty() && own.replace(ANY, "").isBlank()) {
            throw new AssertionError(key.key() + " is placeholders only; give a value: " + raw);
        }
        return expected;
    }

    /** Every tag that is neither markup, nor a style of ours, nor given a value. */
    private record AnyText(Map<String, String> values) implements TagResolver {

        @Override
        public @Nullable Tag resolve(final String name, final ArgumentQueue arguments,
                final Context ctx) {
            if (!this.has(name) || markup(name, arguments, ctx)) {
                return null;
            }
            return Tag.selfClosingInserting(Component.text(ANY));
        }

        @Override
        public boolean has(final String name) {
            return !this.values.containsKey(name) && !MessageService.STYLE_TAGS.contains(name);
        }

        /** A placeholder may share its name with markup that needs arguments, like {@code <key>}. */
        private static boolean markup(final String name, final ArgumentQueue arguments,
                final Context ctx) {
            if (!StandardTags.defaults().has(name) || arguments.hasNext()) {
                return StandardTags.defaults().has(name);
            }
            try {
                return StandardTags.defaults().resolve(name, arguments, ctx) != null;
            } catch (final ParsingException e) {
                return false;
            }
        }
    }
}
