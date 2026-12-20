package net.serlith.sakurabans.core.message;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.command.SakuraCaptionFormatter;
import net.serlith.sakurabans.core.command.SakuraCaptions;
import org.assertj.core.api.Assertions;
import org.incendo.cloud.caption.Caption;
import org.incendo.cloud.caption.CaptionVariable;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Every caption of the language file, rendered with the variables Cloud really gives it. */
class CommandCaptionTest {

    private static final String PREFIX = "command.caption.";
    private static final Pattern TAG = Pattern.compile("<([a-z_]+)>");

    // The variables of each caption in cloud-core 2.1.0 and cloud-minecraft-extras 2.0.1, by the
    // names Cloud uses. A new caption in the language file needs a row here.
    private static final Map<String, List<String>> VARIABLES = Map.ofEntries(
            Map.entry("argument.parse.failure.boolean", List.of("input")),
            Map.entry("argument.parse.failure.number", List.of("input", "min", "max")),
            Map.entry("argument.parse.failure.char", List.of("input")),
            Map.entry("argument.parse.failure.string", List.of("input", "stringMode")),
            Map.entry("argument.parse.failure.uuid", List.of("input")),
            Map.entry("argument.parse.failure.enum", List.of("input", "acceptableValues")),
            Map.entry("argument.parse.failure.regex", List.of("input", "pattern")),
            Map.entry("argument.parse.failure.flag.unknown", List.of("input", "flag")),
            Map.entry("argument.parse.failure.flag.duplicate_flag", List.of("input", "flag")),
            Map.entry("argument.parse.failure.flag.no_flag_started", List.of("input", "flag")),
            Map.entry("argument.parse.failure.flag.missing_argument", List.of("input", "flag")),
            Map.entry("argument.parse.failure.flag.no_permission", List.of("input", "flag")),
            Map.entry("argument.parse.failure.color", List.of("input")),
            Map.entry("argument.parse.failure.duration", List.of("input")),
            Map.entry("argument.parse.failure.aggregate.missing",
                    List.of("input", "component")),
            Map.entry("argument.parse.failure.either",
                    List.of("input", "primary", "fallback")),
            Map.entry("exception.unexpected", List.of()),
            Map.entry("exception.invalid_argument", List.of("cause")),
            Map.entry("exception.no_such_command", List.of("command")),
            Map.entry("exception.no_permission", List.of("permission")),
            Map.entry("exception.invalid_sender", List.of("actual", "expected")),
            Map.entry("exception.invalid_sender_list", List.of("actual", "expected")),
            Map.entry("exception.invalid_syntax", List.of("syntax")),
            Map.entry("sakurabans.target", List.of("input")),
            Map.entry("sakurabans.target-dash", List.of("input")),
            Map.entry("sakurabans.duration", List.of("input")),
            Map.entry("sakurabans.scope", List.of("input")),
            Map.entry("sakurabans.quote", List.of("input")));

    private final SakuraCaptionFormatter formatter = new SakuraCaptionFormatter(
            MiniMessage.miniMessage(),
            TagResolver.resolver("danger", Tag.styling(NamedTextColor.RED)));

    @Test
    void everyCaptionHasItsVariablesListed() {
        final List<String> captions = LangLoader.builtIn().keySet().stream()
                .filter(key -> key.startsWith(PREFIX))
                .map(key -> key.substring(PREFIX.length())).toList();

        Assertions.assertThat(captions).containsExactlyInAnyOrderElementsOf(
                VARIABLES.keySet().stream().map(CommandCaptionTest::langKey)
                        .map(key -> key.substring(PREFIX.length())).toList());
    }

    @Test
    void captionsDoNotCollapseIntoTheSameMessageKey() {
        Assertions.assertThat(VARIABLES.keySet().stream().map(CommandCaptionTest::langKey))
                .doesNotHaveDuplicates();
    }

    private static String langKey(final String captionKey) {
        return SakuraCaptions.messageKey(Caption.of(captionKey));
    }

    @Test
    void everyCaptionRendersWithCloudsVariableNames() {
        VARIABLES.forEach((key, names) -> {
            final String text = LangLoader.builtIn().get(langKey(key));
            final List<CaptionVariable> variables = names.stream()
                    .map(name -> CaptionVariable.of(name, "value of " + name)).toList();

            final String plain = PlainTextComponentSerializer.plainText().serialize(
                    this.formatter.formatCaption(Caption.of(key), FakeCommandActor.theConsole(),
                            text, variables));

            final Matcher tag = TAG.matcher(text);
            while (tag.find()) {
                final String used = tag.group(1);
                if (used.equals("danger") || used.equals("name")) {
                    continue;
                }
                Assertions.assertThat(names.stream().map(SakuraCaptionFormatter::tagName))
                        .as("the tag <%s> of %s", used, key).contains(used);
                Assertions.assertThat(plain).as("the text of %s", key)
                        .contains("value of " + names.stream()
                                .filter(name -> SakuraCaptionFormatter.tagName(name)
                                        .equals(used)).findFirst().orElseThrow());
            }
        });
    }

    @Test
    void variableNamesAreSnakeCased() {
        Assertions.assertThat(SakuraCaptionFormatter.tagName("acceptableValues"))
                .isEqualTo("acceptable_values");
        Assertions.assertThat(SakuraCaptionFormatter.tagName("input")).isEqualTo("input");
    }

    @Test
    void userInputIsNotParsedAsMarkup() {
        final String plain = PlainTextComponentSerializer.plainText().serialize(
                this.formatter.formatCaption(Caption.of("x"), FakeCommandActor.theConsole(),
                        "<input>", List.of(CaptionVariable.of("input", "<red>hi</red>"))));

        Assertions.assertThat(plain).isEqualTo("<red>hi</red>");
    }
}
