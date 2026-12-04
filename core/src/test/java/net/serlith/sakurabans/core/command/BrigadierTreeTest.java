package net.serlith.sakurabans.core.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import io.leangen.geantyref.TypeToken;
import net.serlith.sakurabans.core.command.parser.TokenParsers;
import org.assertj.core.api.Assertions;
import org.incendo.cloud.Command;
import org.incendo.cloud.SenderMapper;
import org.incendo.cloud.brigadier.CloudBrigadierCommand;
import org.incendo.cloud.brigadier.CloudBrigadierManager;
import org.incendo.cloud.component.CommandComponent;
import org.incendo.cloud.parser.ArgumentParser;
import org.incendo.cloud.parser.flag.CommandFlagParser;
import org.incendo.cloud.parser.standard.EnumParser;
import org.incendo.cloud.parser.standard.IntegerParser;
import org.incendo.cloud.parser.standard.LiteralParser;
import org.incendo.cloud.parser.standard.StringParser;
import org.incendo.cloud.parser.standard.UUIDParser;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Every command parsed through the Brigadier tree cloud-brigadier builds from it, as a platform
 * sends it to clients and parses it before Cloud does (S76, D47). Unmapped is what Velocity
 * does; mapped is what Paper and Fidorial do with {@link TokenParsers}.
 */
class BrigadierTreeTest extends CommandTest {

    private static final String UUID = "11111111-2222-3333-4444-555555555555";

    /** Accepted with and without the token mapping. */
    private static final List<String> PLAIN = List.of(
            "ban Steve", "ban Steve -r some reason", "ban Steve -s -d 1h -r some reason",
            "ban 203.0.113.7 -r x", "ban " + UUID, "ban Steve --scope server:survival -r x",
            "ban Steve --server survival -r x", "ban Steve -t hacking",
            "ban Steve --evidence https://example.org/clip -r x",
            "tempban Steve 1h -r x", "tempban Steve 1d12h", "tempban 203.0.113.7 1.5h",
            "ipban Steve", "mute Steve", "tempmute Steve 30m", "ipmute Steve -r x",
            "warn Steve -r x", "kick Steve", "kick Steve --no-record",
            "punish Steve misconduct", "punish Steve misconduct -s",
            "unban Steve", "unban Steve -s", "pardon Steve", "unmute Steve",
            "unwarn Steve --scope all", "unban 203.0.113.7",
            "checkban Steve", "checkmute 203.0.113.7", "checkwarn Steve",
            "history Steve", "history Steve 2", "staffhistory Steve", "staffhistory Steve 2",
            "warns", "warns Steve", "warns Steve 2", "banlist", "banlist 2", "mutelist",
            "warnlist 3",
            "alts Steve", "alts 203.0.113.7", "alts Steve strict", "ipreport",
            "iphistory Steve", "iphistory 203.0.113.7", "namehistory Steve", "lastuuid Steve",
            "geoip Steve", "geoip 203.0.113.7",
            "lockdown", "lockdown -r Maintenance", "lockdown end", "lockdown status",
            "staffrollback Steve 10m", "staffrollback console 1h --confirm",
            "prunehistory Steve", "prunehistory Steve --older-than 30d",
            "sakurabans help", "sakurabans help ban",
            "sakurabans unlink Steve", "sakurabans unlink Steve 203.0.113.7",
            "sakurabans allow add Steve", "sakurabans allow add Steve a long note",
            "sakurabans allow remove Steve", "sakurabans allow check Steve",
            "sakurabans allow list",
            "sakurabans templates list", "sakurabans templates list global",
            "sakurabans templates import", "sakurabans templates import global --confirm",
            "sakurabans templates export global", "sakurabans templates reset Steve",
            "sakurabans templates reset Steve hacking --confirm",
            "sakurabans audit", "sakurabans audit 2", "sakurabans audit --actor Steve",
            "sakurabans audit export",
            "sakurabans info 56", "sakurabans edit 73 scope global",
            "sakurabans edit 73 scope local", "sakurabans edit 73 reason New reason here",
            "sakurabans edit 73 reason \"quoted reason\"", "sakurabans edit 73 duration 2h",
            "sakurabans edit 73 duration permanent", "sakurabans edit 73 extend 1d",
            "sakurabans delete 73", "sakurabans delete 73 --confirm",
            "sakurabans evidence 73 add example.org", "sakurabans privacy export Steve",
            "sakurabans privacy export " + UUID, "sakurabans privacy erase Steve --confirm",
            "sakurabans accept alts", "sakurabans status", "sakurabans reload",
            "sakurabans settings list", "sakurabans settings list global",
            "sakurabans settings list --effective",
            "sakurabans settings reset punishments.reason-required",
            "sakurabans settings reset all global --confirm",
            "sakurabans settings publish", "sakurabans settings publish a b --confirm",
            "sakurabans messages list", "sakurabans messages list en_US",
            "sakurabans messages list en_US global",
            "sakurabans messages reset en_US punish.success",
            "sakurabans messages reset en_US all global --confirm",
            "sakurabans editor", "sakurabans editor settings", "sakurabans applyedits abc123",
            "sakurabans import litebans", "sakurabans import litebans --dry-run",
            "sakurabans reset --confirm",
            "sakurabans addlogin Fake " + UUID + " 10.9.8.7");

    /**
     * Rejected by Brigadier without the token mapping, with "Expected whitespace to end one
     * argument": the table in the docs (getting-started/installation).
     */
    private static final List<String> SPECIAL = List.of(
            // A punishment id as a target.
            "unban #36", "unban #36 -s", "pardon #36", "unmute #36", "unwarn #36",
            "checkban #36", "checkmute #36", "checkwarn #36", "history #36",
            "sakurabans info #56", "sakurabans edit #73 reason New reason",
            "sakurabans delete #73 --confirm",
            // Ranges and wildcards.
            "ban 203.0.113.0/24 -r x", "ban 203.0.*.* -r x", "tempban 203.0.113.0/24 1h -r x",
            "mute 203.0.*.*", "unban 203.0.113.0/24", "checkban 203.0.113.0/24",
            "checkmute 203.0.*.*", "punish 203.0.113.0/24 misconduct", "alts 203.0.113.0/24",
            "prunehistory 203.0.113.0/24", "sakurabans allow add 203.0.113.0/24",
            "sakurabans allow check 203.0.*.*",
            // IPv6 addresses.
            "ban 2001:db8::1 -r x", "tempban 2001:db8::1 1.5h", "tempmute 2001:db8::1 30m",
            "unban 2001:db8::1", "alts 2001:db8::1", "iphistory 2001:db8::1",
            "geoip 2001:db8::1", "sakurabans allow add 2001:db8::1",
            "sakurabans unlink Steve 2001:db8::1",
            "sakurabans addlogin Fake " + UUID + " 2001:db8::1",
            // Scopes as arguments.
            "sakurabans edit 73 scope server:survival", "sakurabans edit 73 scope category:pvp",
            "sakurabans templates list server:survival",
            "sakurabans templates import category:pvp --confirm",
            "sakurabans templates export server:lobby",
            "sakurabans settings list server:survival",
            "sakurabans messages list en_US server:survival",
            "sakurabans messages reset en_US punish.success server:lobby --confirm",
            // Setting keys of another file.
            "sakurabans settings reset limits:groups",
            "sakurabans settings reset limits:groups server:survival --confirm",
            // Evidence links.
            "sakurabans evidence 73 add https://example.org/clip",
            "sakurabans evidence 73 remove https://example.org/clip",
            // Quotes: a token keeps them, word() refuses them.
            "ban \"Steve\"", "sakurabans settings reset \"limits:groups\"");

    /** Single-word {@link StringParser}s whose values are word() characters only. */
    private static final Set<String> WORD_STRINGS = Set.of(
            "punish ladder", "lastuuid name", "staffrollback staff",
            "sakurabans edit duration duration", "sakurabans messages list locale",
            "sakurabans messages reset locale", "sakurabans messages reset key",
            "sakurabans editor section", "sakurabans applyedits code", "sakurabans import source",
            "sakurabans addlogin name", "sakurabans templates reset template");

    private static final Set<Class<?>> STANDARD_PARSERS = Set.of(LiteralParser.class,
            CommandFlagParser.class, StringParser.class, IntegerParser.class, EnumParser.class,
            UUIDParser.class);

    /** What the platforms map the token parsers to: one token up to the next space. */
    private static final class Token implements ArgumentType<String> {

        @Override
        public String parse(final StringReader reader) {
            final int start = reader.getCursor();
            while (reader.canRead() && reader.peek() != ' ') {
                reader.skip();
            }
            return reader.getString().substring(start, reader.getCursor());
        }
    }

    private CommandDispatcher<CommandActor> dispatcher(final boolean mapped) {
        final CloudBrigadierManager<CommandActor, CommandActor> brigadier =
                new CloudBrigadierManager<>(this.manager, SenderMapper.identity());
        if (mapped) {
            for (final Class<? extends ArgumentParser<CommandActor, ?>> type
                    : TokenParsers.CLASSES) {
                map(brigadier, type);
            }
        }
        final CommandDispatcher<CommandActor> dispatcher = new CommandDispatcher<>();
        for (final Command<CommandActor> command : this.manager.commands()) {
            final String name = command.rootComponent().name();
            if (dispatcher.getRoot().getChild(name) == null) {
                dispatcher.getRoot().addChild(brigadier.literalBrigadierNodeFactory()
                        .createNode(name, command,
                                new CloudBrigadierCommand<>(this.manager, brigadier)));
            }
        }
        return dispatcher;
    }

    private static <K extends ArgumentParser<CommandActor, ?>> void map(
            final CloudBrigadierManager<CommandActor, CommandActor> brigadier,
            final Class<K> type) {
        brigadier.registerMapping(TypeToken.get(type),
                builder -> builder.cloudSuggestions().toConstant(new Token()));
    }

    /** {@code null} when the whole line parses to an executable node. */
    private @Nullable String problem(final CommandDispatcher<CommandActor> dispatcher,
            final String line) {
        final ParseResults<CommandActor> parse = dispatcher.parse(line, this.console);
        if (!parse.getExceptions().isEmpty()) {
            return parse.getExceptions().values().iterator().next().getMessage();
        }
        if (parse.getReader().canRead()) {
            return "trailing '" + parse.getReader().getRemaining() + "'";
        }
        if (parse.getContext().getCommand() == null) {
            return "not executable";
        }
        return null;
    }

    private static List<String> all() {
        return Stream.concat(PLAIN.stream(), SPECIAL.stream()).toList();
    }

    @Test
    void withoutTheMappingExactlyTheSpecialInputsAreRejected() {
        final CommandDispatcher<CommandActor> dispatcher = this.dispatcher(false);
        final Map<String, String> rejected = new LinkedHashMap<>();
        for (final String line : all()) {
            final String problem = this.problem(dispatcher, line);
            if (problem != null) {
                rejected.put(line, problem);
            }
        }

        Assertions.assertThat(rejected.keySet()).containsExactlyElementsOf(SPECIAL);
        Assertions.assertThat(rejected.values()).allSatisfy(problem -> Assertions
                .assertThat(problem).contains("Expected whitespace to end one argument"));
    }

    @Test
    void withTheMappingEveryInputParsesToAnExecutableNode() {
        final CommandDispatcher<CommandActor> dispatcher = this.dispatcher(true);
        final Map<String, String> problems = new LinkedHashMap<>();
        for (final String line : all()) {
            final String problem = this.problem(dispatcher, line);
            if (problem != null) {
                problems.put(line, problem);
            }
        }

        Assertions.assertThat(problems).isEmpty();
    }

    @Test
    void theInputsCoverEveryCommand() {
        final Set<String> covered = new LinkedHashSet<>();
        for (final String line : all()) {
            final String[] words = line.split(" ");
            covered.add(words[0]);
            if (words.length > 1 && words[0].equals(SakuraCommands.ROOT)) {
                covered.add(words[0] + " " + words[1]);
            }
        }
        final Set<String> commands = new LinkedHashSet<>();
        for (final Command<CommandActor> command : this.manager.commands()) {
            final List<CommandComponent<CommandActor>> components = command.components();
            final String root = components.get(0).name();
            commands.add(root.equals(SakuraCommands.ROOT) && components.size() > 1
                    && components.get(1).type() == CommandComponent.ComponentType.LITERAL
                    ? root + " " + components.get(1).name() : root);
        }

        Assertions.assertThat(covered).containsAll(commands);
    }

    /**
     * A new argument whose value may hold characters word() refuses must use a parser of
     * {@link TokenParsers}; a new parser class must be added there or here.
     */
    @Test
    void everyArgumentIsMappedOrWordSafe() {
        final List<String> unknown = new ArrayList<>();
        for (final Command<CommandActor> command : this.manager.commands()) {
            final StringBuilder path = new StringBuilder();
            for (final CommandComponent<CommandActor> component : command.components()) {
                final ArgumentParser<CommandActor, ?> parser = component.parser();
                if (component.type() == CommandComponent.ComponentType.LITERAL) {
                    path.append(path.isEmpty() ? "" : " ").append(component.name());
                    continue;
                }
                final String where = path + " " + component.name();
                if (TokenParsers.CLASSES.contains(parser.getClass())) {
                    continue;
                }
                if (!STANDARD_PARSERS.contains(parser.getClass())) {
                    unknown.add(where + ": " + parser.getClass().getName());
                } else if (parser instanceof StringParser<?> string
                        && string.stringMode() == StringParser.StringMode.SINGLE
                        && !WORD_STRINGS.contains(where)) {
                    unknown.add(where + ": single-word StringParser");
                }
            }
        }

        Assertions.assertThat(unknown).isEmpty();
    }
}
