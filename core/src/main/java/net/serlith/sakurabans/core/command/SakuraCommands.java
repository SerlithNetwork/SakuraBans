package net.serlith.sakurabans.core.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.message.MessageService;
import net.serlith.sakurabans.core.permission.Permissions;
import org.incendo.cloud.Command;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.caption.StandardCaptionKeys;
import org.incendo.cloud.component.CommandComponent;
import org.incendo.cloud.exception.CommandExecutionException;
import org.incendo.cloud.exception.InvalidSyntaxException;
import org.incendo.cloud.minecraft.extras.MinecraftExceptionHandler;
import org.incendo.cloud.minecraft.extras.MinecraftHelp;
import org.incendo.cloud.minecraft.extras.caption.RichVariable;
import org.incendo.cloud.parser.standard.StringParser;
import org.incendo.cloud.services.type.ConsumerService;

import java.util.List;
import java.util.Locale;

public final class SakuraCommands {

    public static final String ROOT = "sakurabans";

    private final List<CommandModule> modules;
    private final CommandRegistrar registrar;
    private final CommandRunner runner;
    private final MessageService messages;

    public SakuraCommands(final List<CommandModule> modules, final CommandRegistrar registrar,
            final CommandRunner runner, final MessageService messages) {
        this.modules = List.copyOf(modules);
        this.registrar = registrar;
        this.runner = runner;
        this.messages = messages;
    }

    public void install(final CommandManager<CommandActor> manager) {
        manager.captionRegistry().registerProvider(SakuraCaptions.provider(this.messages));
        MinecraftExceptionHandler.<CommandActor>create(CommandActor::audience)
                .defaultInvalidSenderHandler()
                .defaultNoPermissionHandler()
                .defaultArgumentParsingHandler()
                .handler(CommandExecutionException.class, (formatter, context) -> {
                    this.runner.internalError(context.context().sender(),
                            context.exception().getCause());
                    return null;
                })
                .handler(InvalidSyntaxException.class, (formatter, context) ->
                        context.context().formatCaption(formatter,
                                StandardCaptionKeys.EXCEPTION_INVALID_SYNTAX,
                                RichVariable.of("syntax", Component.text(
                                        "/" + this.syntax(manager, context.exception())))))
                .captionFormatter(new SakuraCaptionFormatter(MiniMessage.miniMessage(),
                        this.messages.currentStyles()))
                .decorator((formatter, context, message) -> Component.empty()
                        .append(this.runner.render(context.context().sender(), MessageKey.PREFIX))
                        .append(message))
                .registerTo(manager);
        manager.exceptionController().registerHandler(Throwable.class, context ->
                this.runner.internalError(context.context().sender(), context.exception()));
        // commands.console-only, read at every use: a reload applies without a restart.
        manager.registerCommandPostProcessor(context -> {
            final CommandActor actor = context.commandContext().sender();
            if (!actor.console() && this.registrar.consoleOnly(
                    context.command().rootComponent().name())) {
                this.runner.send(actor, MessageKey.RESET_CONSOLE_ONLY);
                ConsumerService.interrupt();
            }
        });
        this.help(manager);
        this.modules.forEach(module -> module.register(manager));
    }

    // Cloud's own syntax stops before the flags when the input fails at them; a command that has
    // more components after the ones consumed shows them all.
    private String syntax(final CommandManager<CommandActor> manager,
            final InvalidSyntaxException exception) {
        final List<String> chain = exception.currentChain().stream()
                .map(CommandComponent::name).toList();
        final List<Command<CommandActor>> longer = manager.commands().stream()
                .filter(command -> command.components().size() > chain.size()
                        && command.components().stream().map(CommandComponent::name)
                                .limit(chain.size()).toList().equals(chain))
                .toList();
        if (longer.size() != 1) {
            return exception.correctSyntax();
        }
        final String full = manager.commandSyntaxFormatter().apply(
                (CommandActor) exception.commandSender(), longer.getFirst().components(), null);
        return full.startsWith(exception.correctSyntax()) ? full : exception.correctSyntax();
    }

    private void help(final CommandManager<CommandActor> manager) {
        this.registrar.label(ROOT).ifPresent(root -> {
            // The palette as it is at startup: the help menu's colours are fixed when built.
            final Locale locale = this.messages.defaultLocale();
            final MinecraftHelp<CommandActor> help = MinecraftHelp.<CommandActor>builder()
                    .commandManager(manager)
                    .audienceProvider(actor -> new HelpAudience(actor.audience()))
                    .commandPrefix("/" + root + " help")
                    .colors(MinecraftHelp.helpColors(
                            this.messages.color(MessageKey.PALETTE_MAIN, locale),
                            this.messages.color(MessageKey.PALETTE_ACCENT, locale),
                            this.messages.color(MessageKey.PALETTE_HIGHLIGHT, locale),
                            this.messages.color(MessageKey.PALETTE_MAIN, locale),
                            this.messages.color(MessageKey.PALETTE_ACCENT, locale)))
                    .build();
            this.registrar.builder(manager, ROOT, MessageKey.COMMAND_DESCRIPTION_SAKURABANS)
                    .ifPresent(builder -> manager.command(builder.literal("help")
                            .permission(Permissions.HELP)
                            .optional("query", StringParser.greedyStringParser())
                            .handler(context -> help.queryCommands(
                                    helpQuery(manager, root, context.<String>optional("query")
                                            .orElse("")),
                                    context.sender()))));
        });
    }

    /**
     * The help matches a query against whole command lines, so "settings" finds nothing: it
     * is a subcommand of the root. A query whose first word begins no command, and names one
     * of the root's subcommands, is read as that subcommand.
     */
    static String helpQuery(final CommandManager<CommandActor> manager, final String root,
            final String query) {
        final String text = query.strip();
        final String first = text.split(" ", 2)[0].toLowerCase(Locale.ROOT);
        // Nothing, or only the page of the index.
        if (first.isEmpty() || first.chars().allMatch(Character::isDigit)) {
            return query;
        }
        boolean subcommand = false;
        for (final Command<CommandActor> command : manager.commands()) {
            for (final String alias : command.rootComponent().aliases()) {
                if (alias.toLowerCase(Locale.ROOT).startsWith(first)) {
                    return query;
                }
            }
            final List<CommandComponent<CommandActor>> components = command.components();
            subcommand |= command.rootComponent().aliases().contains(root)
                    && components.size() > 1
                    && components.get(1).type() == CommandComponent.ComponentType.LITERAL
                    && components.get(1).aliases().stream().anyMatch(first::equalsIgnoreCase);
        }
        return subcommand ? root + " " + text : query;
    }

}
