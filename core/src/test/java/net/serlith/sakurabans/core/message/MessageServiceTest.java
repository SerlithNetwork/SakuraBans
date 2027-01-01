package net.serlith.sakurabans.core.message;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.identity.Identity;
import net.kyori.adventure.pointer.Pointers;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.core.RecordingLogger;
import net.serlith.sakurabans.core.configuration.ConfigService;
import net.serlith.sakurabans.core.model.SakuraPunishment;
import net.serlith.sakurabans.core.model.SakuraPunishmentEnd;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

class MessageServiceTest {

    private static final Instant CREATED = Instant.parse("2026-11-18T12:00:00Z");
    private static final UUID STEVE = UUID.fromString("8667ba71-b85a-4004-af54-457a9734eed7");
    private static final TextColor MAIN = TextColor.color(0x102030);
    private static final TextColor ACCENT = TextColor.color(0x405060);
    private static final TextColor HIGHLIGHT = TextColor.color(0x708090);
    /** What these tests read: the shipped file is free to say anything else. */
    private static final String ENGLISH =
            """
            plugin: '<gradient:#102030:#FFFFFF:#102030>Blossom</gradient>'
            prefix: '<plugin> » '
            palette:
              main: '#102030'
              accent: '#405060'
              highlight: '#708090'
              danger: red
            error:
              not-ready: '<prefix><danger>Still starting.</danger>'
            operator:
              console: Console
            type:
              ban: ban
            scope:
              server: 'server <name>'
            time:
              permanent: permanent
              never: never
              separator: ', '
              last-separator: ' and '
              second: '<count> second'
              seconds: '<count> seconds'
              minute: '<count> minute'
              minutes: '<count> minutes'
              hour: '<count> hour'
              hours: '<count> hours'
              day: '<count> day'
              days: '<count> days'
              year: '<count> year'
              years: '<count> years'
            """;

    @TempDir
    private Path dir;

    private final RecordingLogger log = new RecordingLogger();
    private MessageService messages;
    private Formats formats;
    private Placeholders placeholders;

    @BeforeEach
    void prepare() throws Exception {
        Files.writeString(this.dir.resolve("config.yml"),
                "display:\n  timezone: UTC\n  date-format: dd MMM yyyy HH:mm\n");
        Files.createDirectories(this.dir.resolve("lang"));
        Files.writeString(this.dir.resolve("lang/en_US.yml"), ENGLISH);
        final ConfigService config = new ConfigService(this.dir, this.log.logger());
        config.load();
        this.messages = new MessageService(this.dir, config, this.log.logger(),
                new NetworkTotals());
        this.messages.load();
        this.formats = new Formats(this.messages, config);
        this.placeholders = new Placeholders(this.messages, this.formats);
    }

    /** The messages as shipped: a service on a folder without language files. */
    private MessageService shipped() throws Exception {
        final Path fresh = Files.createDirectory(this.dir.resolve("fresh"));
        final ConfigService config = new ConfigService(fresh, this.log.logger());
        config.load();
        final MessageService service = new MessageService(fresh, config, this.log.logger(),
                new NetworkTotals());
        service.load();
        return service;
    }

    private static List<Component> leaves(final Component component) {
        final List<Component> leaves = new ArrayList<>();
        if (component.children().isEmpty()) {
            leaves.add(component);
        }
        component.children().forEach(child -> leaves.addAll(leaves(child)));
        return leaves;
    }

    private static String plain(final Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private static SakuraPunishment punishment(final Victim victim, final String reason,
            final @Nullable Instant expiresAt) {
        return new SakuraPunishment(42, "K7Q2", PunishmentType.BAN, false,
                victim, PlayerOperator.of(UUID.randomUUID(), "Moderator"),
                "in-game", ServerScope.of("lobby"), reason, CREATED, expiresAt,
                "lobby", null, null,
                null, List.of());
    }

    @Test
    void thePrefixIsAvailableEverywhere() {
        assertThat(plain(this.messages.render(MessageKey.ERROR_NOT_READY, Locale.US)))
                .isEqualTo("Blossom » Still starting.");
    }

    @Test
    void theNameAndThePaletteAreDefinedOnceInTheLanguageFile() throws Exception {
        final Component name = this.messages.renderText("<plugin>", Locale.US);
        assertThat(plain(name)).isEqualTo("Blossom");
        final List<Component> letters = leaves(name);
        assertThat(letters.getFirst().color()).isEqualTo(MAIN);
        assertThat(letters.get(3).color()).isNotEqualTo(MAIN);
        assertThat(letters.getLast().color()).isEqualTo(MAIN);
        assertThat(leaves(this.messages.renderText("<main>a</main><accent>b</accent>"
                + "<highlight>c</highlight><danger>d</danger>", Locale.US)))
                .extracting(Component::color)
                .containsExactly(MAIN, ACCENT, HIGHLIGHT, NamedTextColor.RED);

        Files.writeString(this.dir.resolve("lang/de_DE.yml"),
                """
                plugin: '<main>Sakura</main>'
                prefix: '[<plugin>] '
                palette:
                  main: dark_aqua
                  accent: 'not a colour'
                """);
        this.messages.load();

        final Component prefix = this.messages.render(MessageKey.ERROR_NO_PERMISSION,
                Locale.GERMANY);
        assertThat(plain(prefix)).startsWith("[Sakura] ");
        assertThat(this.messages.color(MessageKey.PALETTE_MAIN, Locale.GERMANY))
                .isEqualTo(NamedTextColor.DARK_AQUA);
        assertThat(this.messages.color(MessageKey.PALETTE_ACCENT, Locale.GERMANY))
                .as("not a colour: the built-in one")
                .isEqualTo(this.shipped().color(MessageKey.PALETTE_ACCENT, Locale.US));
        assertThat(this.log.entries("warn")).extracting(RecordingLogger.Entry::format)
                .anyMatch(text -> text.contains("palette.accent") && text.contains("de_DE"));
        assertThat(MessageService.STYLE_TAGS).allSatisfy(tag ->
                assertThat(MiniMessage.miniMessage().tags().has(tag)).isFalse());
    }

    @Test
    void stylesFollowReloadsAndOverrides() throws Exception {
        // Built (and kept) for German before there is a German file.
        assertThat(plain(this.messages.renderText("<prefix>", Locale.GERMANY)))
                .isEqualTo("Blossom » ");
        final Component caption = MiniMessage.miniMessage().deserialize("<main>x</main>",
                this.messages.currentStyles());
        assertThat(leaves(caption).getFirst().color()).isEqualTo(MAIN);

        Files.writeString(this.dir.resolve("lang/de_DE.yml"),
                "plugin: Sakura\nprefix: '[<plugin>] '\npalette:\n  main: dark_aqua\n");
        this.messages.load();
        assertThat(plain(this.messages.renderText("<prefix>", Locale.GERMANY)))
                .isEqualTo("[Sakura] ");
        assertThat(plain(this.messages.renderText("<prefix>", Locale.US)))
                .isEqualTo("Blossom » ");

        this.messages.overrides(Map.of(GlobalScope.INSTANCE,
                Map.of(Locale.GERMANY, Map.of("plugin", "Kirsche"))));
        assertThat(plain(this.messages.renderText("<prefix>", Locale.GERMANY)))
                .isEqualTo("[Kirsche] ");
        this.messages.overrides(Map.of());
        assertThat(plain(this.messages.renderText("<prefix>", Locale.GERMANY)))
                .isEqualTo("[Sakura] ");

        Files.writeString(this.dir.resolve("lang/en_US.yml"),
                Files.readString(this.dir.resolve("lang/en_US.yml"))
                        .replaceFirst("(?m)^  main: .*$", "  main: gold"));
        this.messages.load();
        final Component reloaded = MiniMessage.miniMessage().deserialize("<main>x</main>",
                this.messages.currentStyles());
        assertThat(leaves(reloaded).getFirst().color()).isEqualTo(NamedTextColor.GOLD);
    }

    @Test
    void userTextNeverInjectsTags() {
        final Punishment ban = punishment(PlayerVictim.of(STEVE),
                "<red>hacks</red> <click:run_command:/op>", null);
        final Component rendered = MiniMessage.miniMessage()
                .deserialize("<reason>", this.placeholders.punishment(ban, Locale.US, CREATED,
                        uuid -> Optional.empty(), false));

        assertThat(plain(rendered)).isEqualTo("<red>hacks</red> <click:run_command:/op>");
        assertThat(rendered.color()).isNotEqualTo(NamedTextColor.RED);
        assertThat(rendered.children()).allSatisfy(child ->
                assertThat(child.clickEvent()).isNull());
    }

    @Test
    void everyPunishmentTagResolves() {
        final Punishment ban = new SakuraPunishment(42, "K7Q2", PunishmentType.BAN, false,
                PlayerVictim.of(STEVE), ConsoleOperator.INSTANCE, "console",
                ServerScope.of("lobby"), "Spam", CREATED, CREATED.plus(
                        Duration.ofDays(1).plusHours(12)), "lobby",
                null, new SakuraPunishmentEnd(
                        EndKind.REVOKED, CREATED.plusSeconds(60),
                        Actor.of(PlayerOperator.of(STEVE, "Admin"), "web"),
                        "appeal"), null, List.of());
        final String template = "<victim>|<operator>|<reason>|<duration>|<remaining>|<expires>|"
                + "<id>|<display_id>|<scope>|<type>|<server>|<revoker>|<revoke_reason>";

        final String text = plain(MiniMessage.miniMessage()
                .deserialize(template, this.placeholders.punishment(ban, Locale.US,
                        CREATED.plus(Duration.ofHours(12)), uuid -> Optional.of("Steve"), false)));

        assertThat(text).isEqualTo("Steve|Console|Spam|1 day and 12 hours|1 day|"
                + "20 Nov 2026 00:00|42|K7Q2|server lobby|ban|lobby|Admin|appeal");
    }

    @Test
    void addressesAreCensoredUnlessAllowed() throws Exception {
        final Victim address = AddressVictim.of(InetAddress.getByName("203.0.113.7"));

        assertThat(this.placeholders.victim(address, Locale.US, uuid -> Optional.empty(), false))
                .isEqualTo("203.*.*.*");
        assertThat(this.placeholders.victim(address, Locale.US, uuid -> Optional.empty(), true))
                .isEqualTo("203.0.113.7");
        assertThat(this.placeholders.victim(PlayerVictim.of(STEVE), Locale.US,
                uuid -> Optional.empty(), true)).isEqualTo(STEVE.toString());
    }

    @Test
    void remainingTimeShowsTheTwoLargestUnitsRoundedUp() {
        final Duration days = Duration.ofDays(3).plusHours(4).plusMinutes(5).plusSeconds(6);
        assertThat(this.formats.approximate(days, Locale.US)).isEqualTo("3 days and 5 hours");
        assertThat(this.formats.approximate(Duration.ofHours(2).plusMinutes(5).plusSeconds(9),
                Locale.US)).isEqualTo("2 hours and 6 minutes");
        assertThat(this.formats.approximate(Duration.ofHours(2).plusMinutes(5), Locale.US))
                .isEqualTo("2 hours and 5 minutes");
        assertThat(this.formats.approximate(Duration.ofMinutes(7).plusSeconds(30), Locale.US))
                .isEqualTo("7 minutes and 30 seconds");
        assertThat(this.formats.approximate(Duration.ofMinutes(59).plusSeconds(55), Locale.US))
                .isEqualTo("59 minutes and 55 seconds");
        assertThat(this.formats.approximate(Duration.ofSeconds(42), Locale.US))
                .isEqualTo("42 seconds");
        assertThat(this.formats.approximate(Duration.ZERO, Locale.US)).isEqualTo("0 seconds");
        assertThat(this.formats.approximate(Duration.ofDays(2).plusMinutes(30), Locale.US))
                .isEqualTo("2 days and 1 hour");
        // A unit below the largest that is zero is left out, not replaced by a smaller one.
        assertThat(this.formats.approximate(Duration.ofDays(2), Locale.US)).isEqualTo("2 days");
        assertThat(this.formats.approximate(Duration.ofDays(400), Locale.US))
                .isEqualTo("1 year and 35 days");
    }

    @Test
    void roundingUpTheRemainingTimeCarriesIntoTheLargerUnits() {
        final Duration nearlyOneYear = Duration.ofDays(364).plusHours(23).plusMinutes(59)
                .plusSeconds(57);
        assertThat(this.formats.approximate(nearlyOneYear, Locale.US)).isEqualTo("1 year");
        assertThat(this.formats.approximate(Duration.ofHours(23).plusMinutes(59).plusSeconds(1),
                Locale.US)).isEqualTo("1 day");
        assertThat(this.formats.approximate(Duration.ofDays(1).plusHours(23).plusSeconds(1),
                Locale.US)).isEqualTo("2 days");
        assertThat(this.formats.approximate(Duration.ofDays(729).plusSeconds(1), Locale.US))
                .isEqualTo("2 years");
        // The exact form is not rounded.
        assertThat(this.formats.duration(nearlyOneYear, Locale.US))
                .isEqualTo("364 days, 23 hours, 59 minutes and 57 seconds");
    }

    @Test
    void durationsReadNaturally() {
        assertThat(this.formats.duration(Duration.ofSeconds(1), Locale.US)).isEqualTo("1 second");
        assertThat(this.formats.duration(Duration.ofDays(1).plusHours(12), Locale.US))
                .isEqualTo("1 day and 12 hours");
        assertThat(this.formats.duration(Duration.ofDays(366).plusMinutes(2).plusSeconds(3),
                Locale.US)).isEqualTo("1 year, 1 day, 2 minutes and 3 seconds");
        assertThat(this.formats.duration(Duration.ofMillis(400), Locale.US))
                .isEqualTo("0 seconds");
        assertThat(this.formats.length(punishment(PlayerVictim.of(STEVE), "", null),
                Locale.US)).isEqualTo("permanent");
        assertThat(this.formats.expiry(punishment(PlayerVictim.of(STEVE), "", null),
                Locale.US)).isEqualTo("never");
    }

    @Test
    void localesFallBackToTheirLanguageThenToEnglish() throws Exception {
        Files.writeString(this.dir.resolve("lang/de_DE.yml"), "operator:\n  console: Konsole\n");
        this.messages.load();

        assertThat(this.messages.renderPlain(MessageKey.OPERATOR_CONSOLE, Locale.GERMANY))
                .isEqualTo("Konsole");
        assertThat(this.messages.renderPlain(MessageKey.OPERATOR_CONSOLE,
                Locale.forLanguageTag("de-AT"))).isEqualTo("Konsole");
        assertThat(this.messages.renderPlain(MessageKey.TIME_NEVER, Locale.GERMANY))
                .isEqualTo("never");
        assertThat(this.messages.renderPlain(MessageKey.OPERATOR_CONSOLE, Locale.FRANCE))
                .isEqualTo("Console");
    }

    @Test
    void theEnglishFileGetsTheMessagesItLacksAndIsOtherwiseNeverWritten() throws Exception {
        final Path english = this.dir.resolve("lang/en_US.yml");
        assertThat(english).exists();
        final String edited = "# mine\noperator:\n  console: The Server\n\n# kept\nsource:\n"
                + "  rcon: \"RCON\"\n";
        Files.writeString(english, edited);

        this.messages.load();

        final String saved = Files.readString(english);
        assertThat(saved).startsWith(edited).contains("\ntime:\n", "\n  never: ");
        assertThat(this.messages.renderPlain(MessageKey.OPERATOR_CONSOLE, Locale.US))
                .isEqualTo("The Server");
        assertThat(this.messages.renderPlain(MessageKey.TIME_NEVER, Locale.US)).isNotBlank();
        assertThat(this.log.entries("warn")).extracting(RecordingLogger.Entry::format)
                .noneMatch(text -> text.contains("missing keys"));
        // A section the file lacks as a whole is added as one.
        assertThat(this.log.entries("info")).extracting(RecordingLogger.Entry::format)
                .anyMatch(text -> text.startsWith("Messages: Added to lang/en_US.yml: plugin, ")
                        && text.contains(", time, ") && !text.contains("operator"));

        // Complete now, and other languages are never completed.
        final Path spanish = this.dir.resolve("lang/es_ES.yml");
        Files.writeString(spanish, "operator:\n  console: Consola\n");
        this.messages.load();
        assertThat(english).hasContent(saved);
        assertThat(spanish).hasContent("operator:\n  console: Consola\n");
    }

    @Test
    void brokenOrUnknownEntriesAreReportedNotFatal() throws Exception {
        Files.writeString(this.dir.resolve("lang/es_ES.yml"), "operator: [unclosed\n");
        Files.writeString(this.dir.resolve("lang/it_IT.yml"), "operator:\n  consol: Console\n");

        final List<String> problems = this.messages.load();

        assertThat(this.log.entries("warn")).extracting(RecordingLogger.Entry::format)
                .anyMatch(text -> text.contains("es_ES.yml") && text.contains("ignored"))
                .anyMatch(text -> text.contains("it_IT.yml") && text.contains("operator.consol"));
        // The parser's own message, which has the line; and the caller gets what was logged.
        assertThat(problems)
                .anyMatch(text -> text.startsWith("lang/es_ES.yml") && text.contains("line 2")
                        && !text.contains("\n"))
                .anyMatch(text -> text.contains("it_IT.yml") && text.contains("operator.consol"));
    }

    @Test
    void sendUsesTheAudiencesLocale() throws Exception {
        Files.writeString(this.dir.resolve("lang/de_DE.yml"), "operator:\n  console: Konsole\n");
        this.messages.load();
        final List<Component> received = new ArrayList<>();
        final Audience german = new Audience() {
            @Override
            public void sendMessage(final Component message) {
                received.add(message);
            }

            @Override
            public Pointers pointers() {
                return Pointers.builder().withStatic(Identity.LOCALE, Locale.GERMANY).build();
            }
        };

        this.messages.send(german, MessageKey.OPERATOR_CONSOLE);
        this.messages.send(Audience.empty(), MessageKey.OPERATOR_CONSOLE);

        assertThat(received).extracting(MessageServiceTest::plain).containsExactly("Konsole");
        assertThat(this.messages.localeOf(Audience.empty())).isEqualTo(Locale.US);
    }

    @Test
    void emptyTextsInFilesAreDefinedAndNeverSent() throws Exception {
        Files.writeString(this.dir.resolve("lang/en_US.yml"),
                ENGLISH.replace("console: Console", "console: ''"));
        this.messages.load();
        final List<Component> received = new ArrayList<>();
        final Audience audience = new Audience() {
            @Override
            public void sendMessage(final Component message) {
                received.add(message);
            }
        };

        // Defined as empty: the built-in English text doesn't answer for it.
        assertThat(this.messages.fileText("operator.console", Locale.US)).contains("");
        this.messages.send(audience, MessageKey.OPERATOR_CONSOLE);
        assertThat(received).isEmpty();
        this.messages.send(audience, MessageKey.TYPE_BAN);
        assertThat(received).hasSize(1);
    }
}
