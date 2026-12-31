package net.serlith.sakurabans.core.command.parser;

import net.serlith.sakurabans.core.command.CommandActor;
import net.serlith.sakurabans.core.command.SakuraCaptions;
import net.serlith.sakurabans.core.concurrent.Lifecycle;
import net.serlith.sakurabans.core.configuration.ConfigService;
import net.serlith.sakurabans.core.model.TargetInput;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.platform.OnlinePlayer;
import net.serlith.sakurabans.core.platform.Platform;
import net.serlith.sakurabans.core.player.NameCache;
import net.serlith.sakurabans.core.storage.DisplayIdCodec;
import net.serlith.sakurabans.core.util.Cidrs;
import net.serlith.sakurabans.core.util.InetAddresses;
import net.serlith.sakurabans.core.util.Strings;
import net.serlith.sakurabans.core.util.Uuids;
import org.incendo.cloud.caption.CaptionVariable;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.exception.parsing.ParserException;
import org.incendo.cloud.parser.ArgumentParseResult;
import org.incendo.cloud.parser.ArgumentParser;
import org.incendo.cloud.parser.ParserDescriptor;
import org.incendo.cloud.suggestion.BlockingSuggestionProvider;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jspecify.annotations.Nullable;

import java.util.*;

public final class TargetParser implements ArgumentParser<CommandActor, TargetInput> {

    private static final int SUGGESTIONS = 30;
    private static final String DASH = "-";

    private final Platform platform;
    private final NameCache names;
    private final Lifecycle lifecycle;
    private final DisplayIdCodec displayIds;
    private final ConfigService config;

    public TargetParser(final Platform platform, final NameCache names,
            final Lifecycle lifecycle, final DisplayIdCodec displayIds,
            final ConfigService config) {
        this.platform = platform;
        this.names = names;
        this.lifecycle = lifecycle;
        this.displayIds = displayIds;
        this.config = config;
    }

    public ParserDescriptor<CommandActor, TargetInput> descriptor() {
        return ParserDescriptor.of(this, TargetInput.class);
    }

    @Override
    public ArgumentParseResult<TargetInput> parse(final CommandContext<CommandActor> context,
            final CommandInput input) {
        final String raw = input.peekString();
        // Cloud gives a token that starts with '-' to this parser when it stands where the
        // target does, and to the flags after it: a name like that is only taken in quotes,
        // so the same text never means a player in one place and a flag in another.
        if (raw.startsWith(DASH)) {
            return ArgumentParseResult.failure(new DashException(context, raw));
        }
        final Optional<String> token = QuotedTokens.unquote(raw);
        if (token.isEmpty()) {
            return QuotedTokens.failure(context, raw);
        }
        final Optional<TargetInput> parsed = this.target(token.get());
        if (parsed.isEmpty()) {
            return ArgumentParseResult.failure(new TargetException(context, token.get()));
        }
        input.readString();
        return ArgumentParseResult.success(parsed.get());
    }

    public static Optional<TargetInput> parse(final String token) {
        return parse(token, null, Strings.VANILLA_NAME_LENGTH);
    }

    public static Optional<TargetInput> parse(final String token,
            final @Nullable DisplayIdCodec displayIds, final int maxNameLength) {
        if (token.startsWith("#")) {
            final String text = token.substring(1);
            if (displayIds != null) {
                final OptionalLong id = displayIds.decode(text);
                return id.isPresent()
                        ? Optional.of(new TargetInput.IdInput(id.getAsLong()))
                        : Optional.empty();
            }
            try {
                final long id = Long.parseLong(text);
                return id >= 1 ? Optional.of(new TargetInput.IdInput(id)) : Optional.empty();
            } catch (final NumberFormatException e) {
                return Optional.empty();
            }
        }
        final Optional<TargetInput> uuid = Uuids.parse(token).map(TargetInput.UuidInput::new);
        if (uuid.isPresent()) {
            return uuid;
        }
        if (token.contains("/") || token.contains("*")) {
            return Cidrs.parse(token).map(TargetInput.RangeInput::new);
        }
        final Optional<TargetInput> address =
                InetAddresses.parseLiteral(token).map(TargetInput.AddressInput::new);
        if (address.isPresent()) {
            return address;
        }
        return Strings.isValidPlayerName(token, maxNameLength)
                ? Optional.of(new TargetInput.NameInput(token))
                : Optional.empty();
    }

    /** A target given outside an argument of this parser, such as a flag's value. */
    public Optional<TargetInput> target(final String token) {
        return parse(token, this.displayIds, this.config.settings().players().maxNameLength());
    }

    @Override
    public SuggestionProvider<CommandActor> suggestionProvider() {
        return (BlockingSuggestionProvider.Strings<CommandActor>) this::suggest;
    }

    private Iterable<String> suggest(final CommandContext<CommandActor> context,
            final CommandInput input) {
        if (!this.lifecycle.running()) {
            return Set.of();
        }
        final String prefix =
                QuotedTokens.typed(input.peekString()).toLowerCase(Locale.ROOT);
        final Set<String> suggestions = new LinkedHashSet<>();
        for (final OnlinePlayer player : this.platform.onlinePlayers()) {
            if (player.name().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                suggestions.add(player.name());
            }
        }
        if (this.config.settings().commands().suggestOfflinePlayers()
                && context.sender().hasPermission(Permissions.SUGGEST_OFFLINE)) {
            suggestions.addAll(this.names.suggestions(prefix, SUGGESTIONS));
        }
        final List<String> shown = new ArrayList<>(QuotedTokens.suggestions(
                suggestions.stream().limit(SUGGESTIONS).toList(), input));
        shown.replaceAll(name -> name.startsWith(DASH) ? QuotedTokens.quote(name) : name);
        return shown;
    }

    public static final class DashException extends ParserException {

        DashException(final CommandContext<?> context, final String input) {
            super(TargetParser.class, context, SakuraCaptions.TARGET_DASH,
                    CaptionVariable.of("input", input));
        }
    }

    public static final class TargetException extends ParserException {

        TargetException(final CommandContext<?> context, final String input) {
            super(TargetParser.class, context, SakuraCaptions.TARGET,
                    CaptionVariable.of("input", input));
        }
    }

}
