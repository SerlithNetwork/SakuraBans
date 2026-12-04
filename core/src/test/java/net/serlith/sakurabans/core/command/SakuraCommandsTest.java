package net.serlith.sakurabans.core.command;

import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.core.concurrent.LifecycleState;
import net.serlith.sakurabans.core.permission.Permissions;
import org.assertj.core.api.Assertions;
import org.incendo.cloud.context.CommandContext;
import org.jooq.exception.DataAccessException;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLTransientConnectionException;
import java.util.List;
import java.util.concurrent.CompletionException;

/** Errors, help and the lifecycle through Cloud on Adventure 5.2 (open question 14.1). */
class SakuraCommandsTest extends CommandTest {

    @Test
    void parserErrorsUseOurCaptionsWithThePrefix() {
        this.run(this.console, "ban seventeen_letters");

        Assertions.assertThat(this.console.last()).startsWith("SakuraBans ...🖉 ")
                .contains("'seventeen_letters' is not a player, UUID, address or #id.");
    }

    @Test
    void cloudsOwnErrorsComeFromTheLanguageFileToo() {
        this.run(this.console, "tempban Steve forever");
        Assertions.assertThat(this.console.last()).contains("'forever' is not a duration");

        this.run(this.console, "ban");
        Assertions.assertThat(this.console.last()).contains("Usage: /ban <target> [--silent");

        final FakeCommandActor player = FakeCommandActor.player(MOD, "Mod");
        this.run(player, "ban Steve");
        Assertions.assertThat(player.last()).contains("You don't have permission to do that.");
    }

    @Test
    void flagsTheSenderMayNotUseAreRefused() {
        final FakeCommandActor mod =
                FakeCommandActor.player(MOD, "Mod", Permissions.punish(PunishmentType.BAN));

        this.run(mod, "ban Steve -s -r griefing");

        Assertions.assertThat(mod.last()).contains("You can't use the flag");
    }

    @Test
    void helpRenders() {
        this.run(this.console, "sakurabans help");
        Assertions.assertThat(String.join("\n", this.console.texts()))
                .contains("Help (1/", "/alts <target> [strictness]");

        this.console.clear();
        this.run(this.console, "sakurabans help ban");
        Assertions.assertThat(String.join("\n", this.console.texts()))
                .contains("/ban <target> [--silent");
    }

    @Test
    void helpFindsTheSubcommandsOfTheRootByName() {
        for (final String topic : new String[] {"settings", "messages"}) {
            this.console.clear();
            this.run(this.console, "sakurabans help " + topic);
            Assertions.assertThat(String.join("\n", this.console.texts())).as(topic)
                    .doesNotContain("No results")
                    .contains("/sakurabans " + topic + " list", "/sakurabans " + topic + " reset");
        }
        this.console.clear();
        this.run(this.console, "sb help audit");
        Assertions.assertThat(String.join("\n", this.console.texts()))
                .doesNotContain("No results").contains("audit");

        // A root command still wins, the page of the index stays a page, and what is
        // no command at all still says so.
        Assertions.assertThat(SakuraCommands.helpQuery(this.manager, "sakurabans", "history 2"))
                .isEqualTo("history 2");
        Assertions.assertThat(SakuraCommands.helpQuery(this.manager, "sakurabans", "2"))
                .isEqualTo("2");
        Assertions.assertThat(SakuraCommands.helpQuery(this.manager, "sakurabans", ""))
                .isEmpty();
        this.console.clear();
        this.run(this.console, "sb help nonsense");
        Assertions.assertThat(String.join("\n", this.console.texts())).contains("No results");
    }

    @Test
    void handlersRefuseWorkUntilRunning() {
        this.lifecycle.advanceTo(LifecycleState.STOPPING);

        this.run(this.console, "banlist");

        Assertions.assertThat(this.console.last()).contains("still starting");
    }

    @Test
    void afterFailedStartsEveryCommandSaysSoAndNothingRuns() {
        this.lifecycle.failStart();
        this.lifecycle.advanceTo(LifecycleState.STOPPED);

        // A handler behind the runner, one that isn't (help), and input that wouldn't parse.
        for (final String line : List.of("banlist", "sakurabans help", "ban not-a-name",
                "sb reload")) {
            this.console.clear();
            this.run(this.console, line);
            Assertions.assertThat(this.console.texts()).as(line).singleElement().asString()
                    .contains("failed to start", "See the console");
        }

        this.console.clear();
        Assertions.assertThat(this.manager.suggestionFactory()
                .suggestImmediately(this.console, "ban ").list()).isEmpty();
        Assertions.assertThat(this.console.texts()).as("asking for suggestions says nothing")
                .isEmpty();
    }

    @Test
    void databasesThatDoNotAnswerHaveTheirOwnText() throws Throwable {
        final CommandContext<CommandActor> context = new CommandContext<>(this.console,
                this.manager);
        final List<Throwable> unreachable = List.of(
                new DataAccessException("SQL [select 1]", new SQLTransientConnectionException(
                        "SakuraBans - Connection is not available, request timed out")),
                new CompletionException(new DataAccessException("SQL [select 1]",
                        new SQLNonTransientConnectionException("connection closed"))),
                // PostgreSQL's own exception type: told by its SQLSTATE class.
                new DataAccessException("SQL [select 1]",
                        new SQLException("An I/O error occurred", "08006")));
        for (final Throwable failure : unreachable) {
            this.console.clear();
            this.manager.exceptionController().handleException(context, failure);
            Assertions.assertThat(this.console.last()).as(failure.toString())
                    .contains("The database didn't answer in time, so nothing was changed."
                            + " Try again in a moment (incident ")
                    .doesNotContain("Something went wrong");
        }
        final int logged = this.log.entries("error").size();
        Assertions.assertThat(logged).as("logged with the stack trace, as before")
                .isGreaterThanOrEqualTo(unreachable.size());

        this.manager.exceptionController().handleException(context, new DataAccessException(
                "SQL [insert]", new SQLException("duplicate key", "23505")));
        Assertions.assertThat(this.console.last())
                .contains("Something went wrong. Please tell an administrator (incident ");
    }

    @Test
    void namesAndAliasesComeFromTheConfiguration() {
        Assertions.assertThat(this.manager.rootCommands())
                .contains("sakurabans", "ban", "tempban", "punish", "unban", "history",
                        "lastuuid");

        this.run(this.console, "sb help");
        Assertions.assertThat(this.console.texts()).anyMatch(text -> text.contains("Help (1/"));
    }

    @Test
    void choiceListInParseErrorIsRendered() {
        this.run(this.console, "alts Steve nonsense");

        Assertions.assertThat(this.console.last())
                .contains("'nonsense' is not one of ")
                .contains("lenient, normal, stern, strict")
                .doesNotContain("<");
    }

    @Test
    void whatEscapesHandlerIsRenderedThroughTheMessages() {
        final CommandContext<CommandActor> context = new CommandContext<>(this.console,
                this.manager);

        Assertions.assertThatCode(() -> this.manager.exceptionController()
                .handleException(context, new IllegalStateException("boom")))
                .doesNotThrowAnyException();

        Assertions.assertThat(this.console.last())
                .contains("Something went wrong. Please tell an administrator (incident ")
                .doesNotContain("<danger>");
    }

    @Test
    void theUsageLineListsTheFlagsWhenTheInputFailsAtThem() {
        this.run(this.console, "ban Steve 1h -r Griefing");

        Assertions.assertThat(this.console.last()).contains("Usage: /ban <target> [--silent");
    }
}
