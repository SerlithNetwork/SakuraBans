package net.serlith.sakurabans.core.command;

import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.admin.*;
import net.serlith.sakurabans.core.command.module.*;
import net.serlith.sakurabans.core.command.parser.ScopeParser;
import net.serlith.sakurabans.core.command.parser.TargetParser;
import net.serlith.sakurabans.core.configuration.TemplateFiles;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.importer.ImportSources;
import net.serlith.sakurabans.core.message.Formats;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.player.SakuraIntegrationRegistry;
import net.serlith.sakurabans.core.player.TargetResolver;
import net.serlith.sakurabans.core.player.UuidResolver;
import net.serlith.sakurabans.core.punish.ResetService;
import net.serlith.sakurabans.core.storage.repository.AuditRepository;
import net.serlith.sakurabans.core.storage.repository.EditorSessionRepository;
import net.serlith.sakurabans.core.storage.repository.InstanceRepository;
import net.serlith.sakurabans.core.storage.repository.PunishmentResetRepository;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

import java.net.InetAddress;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** The command layer of {@code CoreComponents}, installed on a {@link TestCommandManager}. */
public abstract class CommandTest extends ServiceTest {

    private static final InetAddress SENDER_ADDRESS =
            InetAddresses.parseLiteral("203.0.113.253").orElseThrow();

    protected final TestCommandManager manager = new TestCommandManager();
    protected final FakeCommandActor console = FakeCommandActor.theConsole();
    protected InstanceRegistry registry;
    protected EditorClient editorClient;
    protected EditorService editor;
    protected final FakeEditorSockets editorSockets = new FakeEditorSockets();
    protected EditorLines editorLines;
    protected EditorWatcher editorWatcher;

    @AfterEach
    final void stopEditorClient() {
        this.editorWatcher.stop();
        this.registry.stop();
        this.editorClient.stop();
    }

    @BeforeEach
    final void installCommands() {
        this.registry = new InstanceRegistry(this.dir, this.config, this.platform,
                new InstanceRepository(this.storage), this.executors, this.clock,
                this.log.logger());
        this.editorClient = new EditorClient(this.config, this.executors.worker(),
                this.log.logger());
        this.editor = new EditorService(this.config, this.settingsService, this.messageTemplates,
                this.templates, new EditorSessionRepository(this.storage),
                new AuditRepository(this.storage), this.editorClient,
                new EditorSeal(new SecureRandom()), this.platform, this.registry, this.clock,
                this.log.logger());
        this.editorLines = new EditorLines(this.messages, this.platform);
        this.editorWatcher = new EditorWatcher(this.config, this.editor, this.editorConnector(),
                this.editorLines, this.platform, this.executors, this.editorTiming(), this.clock,
                this.log.logger());
        final CommandRegistrar registrar = new CommandRegistrar(this.config, this.messages);
        final CommandRunner runner =
                new CommandRunner(this.lifecycle, this.messages, this.log.logger());
        final Replies replies =
                new Replies(runner, this.placeholders, this.names, this.config, this.clock,
                        this.messages, this.counts, this.delegatingCountries());
        final TargetParser targetParser =
                new TargetParser(this.platform, this.names, this.lifecycle, this.displayIds,
                        this.config);
        final PunishFlags flags = new PunishFlags(new ScopeParser(this.scopes));
        final Pager pager = new Pager(runner, replies, this.clock);
        final TargetResolver targets = new TargetResolver(this.platform, this.names,
                this.players, new UuidResolver(new SakuraIntegrationRegistry(), this.platform,
                        this.config, this.log.logger()));
        final AuditLines auditLines = new AuditLines(registrar, runner, replies,
                this.placeholders, new Formats(this.messages, this.config), this.displayIds,
                this.names);
        new SakuraCommands(List.of(
                new PunishCommands(registrar, runner, replies, flags, targetParser, targets,
                        this.service, this.names, this.config, this.scopes,
                        new ScopeAccess(this.config), this.templates, this.autoBans,
                        this.registry),
                new LadderCommands(registrar, runner, replies, flags, targetParser, targets,
                        this.service, this.names, this.scopes, new ScopeAccess(this.config),
                        this.templates, this.registry),
                new RevokeCommands(registrar, runner, replies, flags, targetParser, targets,
                        this.service, this.scopes, new ScopeAccess(this.config), this.config,
                        new ConfirmationTracker(this.clock)),
                new CheckCommands(registrar, runner, replies, pager, targetParser, targets,
                        this.service, this.config, flags, this.scopes),
                new HistoryCommands(registrar, runner, pager, targetParser, targets,
                        this.service, flags, this.scopes),
                new AltCommands(registrar, runner, pager, replies, new Formats(this.messages,
                        this.config), targetParser, targets, this.players, this.clock,
                        this.altService, this.platform, this.config,
                        this.delegatingCountries(), this.presence),
                new GeoIpCommands(registrar, runner, replies, targetParser, targets,
                        this.delegatingCountries()),
                new AllowCommands(registrar, runner, replies, new Formats(this.messages,
                        this.config), targetParser, targets, this.allowList, this.names,
                        this.placeholders),
                new TemplateCommands(registrar, runner, this.templates,
                        new TemplateFiles(this.dir), new ConfirmationTracker(this.clock),
                        this.executors.worker(), this.clock, targetParser, targets,
                        new ScopeParser(this.scopes)),
                new AuditCommands(registrar, runner, replies, auditLines, pager, targetParser,
                        targets, new AuditRepository(this.storage), this.displayIds,
                        this.templates, this.dir, Runnable::run, this.clock),
                new EditCommands(registrar, runner, replies, this.placeholders,
                        new Formats(this.messages, this.config), auditLines, this.service,
                        new AuditRepository(this.storage),
                        this.displayIds, new ScopeParser(this.scopes),
                        new ConfirmationTracker(this.clock), this.clock),
                new AdminCommands(registrar, runner, replies, this.placeholders,
                        new Formats(this.messages, this.config), flags, targetParser, targets,
                        this.service, this.punishments, this.lockdowns, this.scopes,
                        this.config, this.messages, this.platform,
                        new ConfirmationTracker(this.clock), this.settingsService,
                        this.messageTemplates, this.registry, Runnable::run, this.clock,
                        this.autoBans, this.storage, this.log.logger()),
                new OverrideCommands(registrar, runner, this.settingsService,
                        this.messageTemplates, new ConfirmationTracker(this.clock),
                        new ScopeParser(this.scopes), this.registry),
                new EditorCommands(registrar, runner, this.editor, this.editorWatcher,
                        this.editorLines, new Formats(this.messages, this.config)),
                new ImportCommands(registrar, runner, this.importJobs(this.importSources()),
                        new ConfirmationTracker(this.clock), this.platform),
                new MaintenanceCommands(registrar, runner, flags, new ResetService(
                        new PunishmentResetRepository(this.storage), this.mutes, this.ranges,
                        this.counts, this.syncService, this.clock, this.log.logger()), this.players,
                        this.names, this.scopes, new ConfirmationTracker(this.clock),
                        this.clock, this.config)),
                registrar, runner, this.messages).install(this.manager);
    }

    /** The watcher's network: the in-memory sockets unless a test talks to a real site. */
    protected EditorSocket.Connector editorConnector() {
        return this.editorSockets;
    }

    /** Quick retries; pings and checks only when a test asks. */
    protected EditorWatcher.Timing editorTiming() {
        return new EditorWatcher.Timing(Duration.ofHours(1), Duration.ofHours(1),
                Duration.ofMinutes(2), List.of(Duration.ofMillis(10), Duration.ofMillis(20)));
    }

    protected ImportSources importSources() {
        return ImportSources.standard();
    }

    /**
     * Other servers of the network, as their heartbeats wrote them to the registry: punish
     * commands only take a server or category that is known.
     */
    protected final void network(final String... servers) {
        final InstanceRepository repository = new InstanceRepository(this.storage);
        for (final String server : servers) {
            repository.write(new InstanceRepository.Instance("id-" + server, server,
                    List.of(server + "-games"), "paper", "test", this.now.get(), this.now.get(),
                    "{}"), this.now.get().minus(InstanceRegistry.STALE)).join();
        }
        this.registry.start().join();
    }

    /** One of the lines the sender got is this message. */
    protected final void said(final FakeCommandActor actor, final MessageKey key,
            final Object... namesAndValues) {
        Assertions.assertThat(actor.texts()).anyMatch(this.saying(key, namesAndValues));
    }

    /** The last line the sender got is this message. */
    protected final void saidLast(final FakeCommandActor actor, final MessageKey key,
            final Object... namesAndValues) {
        Assertions.assertThat(actor.last()).matches(this.saying(key, namesAndValues));
    }

    protected final void neverSaid(final FakeCommandActor actor, final MessageKey key,
            final Object... namesAndValues) {
        Assertions.assertThat(actor.texts()).noneMatch(this.saying(key, namesAndValues));
    }

    /** The lines the sender got, without the prefix. */
    protected final List<String> lines(final FakeCommandActor actor) {
        return this.stripped(actor.texts());
    }

    protected final List<String> lines(final FakeOnlinePlayer player) {
        return this.stripped(player.messages().stream().map(ServiceTest::plain).toList());
    }

    protected final List<String> stripped(final List<String> lines) {
        final String prefix = this.prefix();
        return lines.stream()
                .map(line -> line.startsWith(prefix) ? line.substring(prefix.length()) : line)
                .toList();
    }

    /** A message as {@link #lines} shows it: every placeholder given, no prefix. */
    protected final String line(final MessageKey key, final Object... namesAndValues) {
        return this.stripped(List.of(this.rendered(key, namesAndValues))).getFirst();
    }

    protected final void known(final UUID uuid, final String name) {
        this.players.recordConnection(uuid, name, this.now.get(), this.home, null).join();
    }

    /**
     * Runs a command line. A player sender is online, as in game, with its permissions, so the
     * services it calls authorize it the same way.
     */
    protected final void run(final CommandActor actor, final String line) {
        if (actor instanceof FakeCommandActor fake && !fake.console()
                && fake.uuid().isPresent()) {
            final UUID uuid = fake.uuid().get();
            final String[] nodes = fake.permissions().toArray(String[]::new);
            this.platform.online(uuid).ifPresentOrElse(online -> online.grant(nodes),
                    () -> this.platform.join(uuid, fake.name(), SENDER_ADDRESS).grant(nodes));
        }
        this.manager.run(actor, line);
    }
}
