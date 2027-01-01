package net.serlith.sakurabans.core.command.parser;

import net.serlith.sakurabans.core.command.CommandActor;
import org.incendo.cloud.parser.ArgumentParser;

import java.util.List;

/**
 * The parsers that read one whitespace-delimited token of any characters. Without a mapping,
 * cloud-brigadier sends them as {@code word()}, which rejects {@code # / * :} and the like, so
 * every platform maps every class here: clients are told {@code string()}, which takes such a
 * value in double quotes ({@link QuotedTokens}), and a platform that can parses with a token
 * type of its own, which needs no quotes. Cloud looks a mapping up by the parser's
 * exact class, hence the classes and not a common interface.
 */
public final class TokenParsers {

    public static final List<Class<? extends ArgumentParser<CommandActor, ?>>> CLASSES = List.of(
            TargetParser.class,
            TargetOrPageParser.class,
            ScopeParser.class,
            ScopeParser.ConfigParser.class,
            ScopeParser.FilterParser.class,
            DurationParser.class,
            TokenParser.class);

    private TokenParsers() {
    }
}
