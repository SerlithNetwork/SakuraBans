package net.serlith.sakurabans.core.bootstrap;

import net.serlith.sakurabans.core.admin.*;
import net.serlith.sakurabans.core.alts.AltService;
import net.serlith.sakurabans.core.alts.SakuraAllowListService;
import net.serlith.sakurabans.core.command.*;
import net.serlith.sakurabans.core.command.module.*;
import net.serlith.sakurabans.core.command.parser.ScopeParser;
import net.serlith.sakurabans.core.command.parser.TargetParser;
import net.serlith.sakurabans.core.concurrent.Lifecycle;
import net.serlith.sakurabans.core.concurrent.SakuraExecutors;
import net.serlith.sakurabans.core.configuration.ConfigService;
import net.serlith.sakurabans.core.configuration.TemplateFiles;
import net.serlith.sakurabans.core.configuration.settings.SyncMode;
import net.serlith.sakurabans.core.data.SakuraPlayerDataService;
import net.serlith.sakurabans.core.enforce.*;
import net.serlith.sakurabans.core.event.SakuraEventBus;
import net.serlith.sakurabans.core.geoip.GeoIpDownloader;
import net.serlith.sakurabans.core.geoip.GeoIpService;
import net.serlith.sakurabans.core.geoip.MaxMindCountryDatabase;
import net.serlith.sakurabans.core.importer.ImportJobs;
import net.serlith.sakurabans.core.importer.ImportRunner;
import net.serlith.sakurabans.core.importer.ImportSources;
import net.serlith.sakurabans.core.importer.SelfImport;
import net.serlith.sakurabans.core.limit.CooldownTracker;
import net.serlith.sakurabans.core.limit.LimitService;
import net.serlith.sakurabans.core.message.Formats;
import net.serlith.sakurabans.core.message.MessageService;
import net.serlith.sakurabans.core.message.NetworkTotals;
import net.serlith.sakurabans.core.message.Placeholders;
import net.serlith.sakurabans.core.model.StoredTemplate;
import net.serlith.sakurabans.core.notify.NotificationService;
import net.serlith.sakurabans.core.notify.Throttle;
import net.serlith.sakurabans.core.notify.WebhookService;
import net.serlith.sakurabans.core.permission.*;
import net.serlith.sakurabans.core.placeholder.PlaceholderBridges;
import net.serlith.sakurabans.core.placeholder.PlaceholderValues;
import net.serlith.sakurabans.core.platform.LatePlatform;
import net.serlith.sakurabans.core.player.NameCache;
import net.serlith.sakurabans.core.player.NameLookup;
import net.serlith.sakurabans.core.player.OnlinePresence;
import net.serlith.sakurabans.core.player.SakuraIntegrationRegistry;
import net.serlith.sakurabans.core.player.TargetResolver;
import net.serlith.sakurabans.core.player.UuidResolver;
import net.serlith.sakurabans.core.punish.*;
import net.serlith.sakurabans.core.scope.SakuraScopeService;
import net.serlith.sakurabans.core.storage.*;
import net.serlith.sakurabans.core.storage.repository.*;
import net.serlith.sakurabans.core.sync.PacketCodec;
import net.serlith.sakurabans.core.sync.SqlPollingTransport;
import net.serlith.sakurabans.core.sync.SyncService;
import net.serlith.sakurabans.core.sync.SyncTransport;
import net.serlith.sakurabans.core.template.SakuraTemplateService;
import net.serlith.sakurabans.core.util.BuildConstants;
import net.serlith.sakurabans.core.util.ReleaseChannel;

import java.security.SecureRandom;
import java.time.InstantSource;
import java.util.List;
import java.util.UUID;

final class CoreComponents {

    // Layer 0
    private final CoreEnvironment environment;
    private final InstantSource clock;
    private final Lifecycle lifecycle;
    private final LatePlatform platform;
    private final SakuraExecutors executors;

    // Layer 1
    private final ConfigService config;
    private final MessageService messages;
    private final AddressHasher hasher;
    private final StorageService storage;
    private final DatabaseClock databaseClock;
    private final MetaRepository meta;
    private final DisplayIdCodec displayIds;
    private final PlayerRepository players;
    private final ScopeRepository scopes;
    private final PunishmentRepository punishments;
    private final TemplateRepository templateRepository;
    private final Formats formats;
    private final Placeholders placeholders;
    private final PunishmentCounts counts;
    private final GeoIpService geoip;

    // Layer 2
    private final SakuraIntegrationRegistry integrations;
    private final SakuraEventBus events;
    private final SyncService sync;
    private final SakuraAllowListService allowList;
    private final AltService altService;
    private final ActiveRangeCache ranges;
    private final SyncReceiver syncReceiver;
    private final NameCache names;
    private final UuidResolver uuids;
    private final SakuraScopeService scopeService;
    private final OnlinePresence presence;

    // Layer 3
    private final PermissionService permissions;
    private final ExemptionService exemption;
    private final LimitService limits;
    private final SakuraTemplateService templates;
    private final WarningActions warningActions;
    private final NotificationService notifications;
    private final AltAutoBans altAutoBans;
    private final LockdownService lockdowns;
    private final WebhookService webhooks;
    private final SakuraSettingsService settingsService;
    private final SakuraMessageTemplateService messageTemplates;
    private final InstanceRegistry registry;
    private final EditorClient editorClient;
    private final EditorService editor;
    private final EditorWatcher editorWatcher;
    private final EditorLines editorLines;
    private final SakuraPlayerDataService playerData;

    // Layer 4, and the layer 3 services that take a layer 4 implementation of their interface
    private final EnforcementMessages enforcementMessages;
    private final LocalEnforcer enforcer;
    private final SakuraPunishmentService punishmentService;
    private final ResetService resetService;
    private final ExpirySweeper sweeper;
    private final LoginGate loginGate;
    private final ChatGate chatGate;
    private final ImportJobs imports;
    private final PlaceholderValues placeholderValues;
    private final PlaceholderBridges placeholderBridges;

    // Layer 5
    private final SakuraCommands commands;

    CoreComponents(final CoreEnvironment environment, final InstantSource clock) {
        this.environment = environment;
        this.clock = clock;
        final UUID instanceId = UUID.randomUUID();
        this.lifecycle = new Lifecycle();
        this.platform = new LatePlatform();
        this.executors = new SakuraExecutors(
                failure -> environment.logger().error("A background task failed", failure));

        this.config = new ConfigService(environment.dataDirectory(), environment.logger(),
                clock, environment.environment());
        final NetworkTotals totals = new NetworkTotals();
        this.messages = new MessageService(environment.dataDirectory(), this.config,
                environment.logger(), totals);
        this.hasher = new AddressHasher();
        this.storage = new StorageService(environment.stateDirectory(), this.config,
                new SchemaManager(environment.logger(), ReleaseChannel.current()), this.hasher,
                this.executors, environment.logger());
        this.databaseClock = new DatabaseClock(this.storage, clock, environment.logger());
        final Lease lease = new Lease(this.storage, instanceId);
        this.meta = new MetaRepository(this.storage);
        this.players = new PlayerRepository(this.storage, this.hasher);
        this.displayIds = new DisplayIdCodec(this.meta, this.config);
        this.scopes = new ScopeRepository(this.storage);
        this.sync = new SyncService(SyncTransport.enabledWhen(
                () -> this.config.storage().sync().mode() == SyncMode.SQL,
                new SqlPollingTransport(this.storage,
                        new PacketCodec(instanceId, environment.logger()), this.executors,
                        this.config, this.databaseClock, environment.logger())),
                environment.logger());
        this.events = new SakuraEventBus(environment.logger());
        this.allowList = new SakuraAllowListService(
                new AllowListRepository(this.storage, this.hasher), this.hasher, this.sync,
                this.config, clock);
        this.punishments = new PunishmentRepository(this.storage, this.hasher,
                new PunishmentMapper(this.displayIds::display), this.allowList);
        this.counts = new PunishmentCounts(this.punishments, totals, this.events, this.config,
                this.executors, clock, environment.logger());
        final AuditRepository audit = new AuditRepository(this.storage);
        this.templateRepository = new TemplateRepository(this.storage, this.hasher,
                this.allowList);
        final TemplateFiles templateFiles = new TemplateFiles(environment.dataDirectory());
        this.formats = new Formats(this.messages, this.config);
        this.placeholders = new Placeholders(this.messages, this.formats);
        // A lambda, not a method reference: MaxMind's reader is only loaded when it runs, which
        // is only where geoip.enabled is true.
        this.geoip = new GeoIpService(environment.dataDirectory(), this.config, this.executors,
                file -> MaxMindCountryDatabase.open(file),
                new GeoIpDownloader(GeoIpDownloader.MAXMIND, this.executors.worker()), clock,
                environment.logger());

        this.integrations = new SakuraIntegrationRegistry();
        this.names = new NameCache();
        this.uuids = new UuidResolver(this.integrations, this.platform, this.config,
                environment.logger());
        final TargetResolver targets =
                new TargetResolver(this.platform, this.names, this.players, this.uuids);
        this.scopeService = new SakuraScopeService(this.config, this.platform,
                environment.proxy(), environment.logger());
        // The registry (layer 3) is built below; its id is read when a row is written.
        this.presence = new OnlinePresence(this.platform,
                new OnlinePlayerRepository(this.storage), () -> this.registry().id(),
                InstanceRegistry.ALIVE, clock, environment.logger());

        this.altService = new AltService(this.players, this.punishments, this.allowList,
                clock);
        this.ranges = new ActiveRangeCache(this.punishments, this.players, this.allowList,
                clock);
        final MuteCache mutes = new MuteCache(this.punishments, this.scopeService, this.config,
                clock, this.ranges);
        this.permissions = new PermissionService(this.platform,
                LuckPermsBridge.standard(environment.logger()), this.executors.worker(),
                environment.logger());
        this.exemption = new ExemptionService(this.config, this.permissions,
                environment.logger(), this.names::name);
        final AuthorizationService authorization = new AuthorizationService(
                this.permissions, this.exemption, this.punishments, this.config,
                TemplateGuard.lazy(this::templateGuard));
        this.limits = new LimitService(this.config, this.permissions, new CooldownTracker(),
                clock);
        this.templates = new SakuraTemplateService(this.templateRepository, this.meta,
                templateFiles, authorization, this.sync, clock, this.config, this.scopeService,
                this.platform, environment.logger());
        final TemplateActions templateActions = new TemplateActions(this.platform, this.names,
                environment.logger());
        this.warningActions = new WarningActions(this.events, this.config, this.platform,
                this.names, environment.logger());
        this.webhooks = new WebhookService(this.events, this.config, this.messages,
                this.placeholders, this.formats, this.scopeService, this.names, this.executors,
                clock, environment.logger());
        final OverrideRepository overrides = new OverrideRepository(this.storage);
        this.settingsService = new SakuraSettingsService(this.config, overrides,
                authorization, this.sync, clock, environment.logger());
        this.messageTemplates = new SakuraMessageTemplateService(this.messages, overrides,
                authorization, this.sync, clock);
        this.registry = new InstanceRegistry(environment.stateDirectory(), this.config,
                this.platform, new InstanceRepository(this.storage), this.executors, clock,
                environment.logger());
        this.editorClient = new EditorClient(this.config, this.executors.worker(),
                environment.logger());
        this.editor = new EditorService(this.config, this.settingsService, this.messageTemplates,
                this.templates, new EditorSessionRepository(this.storage), audit,
                this.editorClient,
                new EditorSeal(new SecureRandom()), this.platform, this.registry, clock,
                environment.logger());
        this.editorLines = new EditorLines(this.messages, this.platform);
        this.editorWatcher = new EditorWatcher(this.config, this.editor,
                this.editorClient::connect, this.editorLines, this.platform, this.executors,
                EditorWatcher.Timing.DEFAULT, clock, environment.logger());
        this.lockdowns = new LockdownService(new LockdownRepository(this.storage),
                this.permissions, this.allowList, this.sync, this.config, clock,
                environment.logger());
        this.notifications = new NotificationService(this.platform, this.messages,
                this.placeholders, new NameLookup(this.names, this.players), this.config,
                this.events, new Throttle(clock), this.sync, this.executors.worker(),
                clock, this.counts, environment.logger());

        this.enforcementMessages =
                new EnforcementMessages(this.messages, this.placeholders, this.names,
                        ref -> this.templates.definition(ref).map(StoredTemplate::template),
                        clock, this.counts, this.geoip);
        this.enforcer = new LocalEnforcer(this.platform, this.scopeService, this.punishments,
                mutes, this.enforcementMessages, this.config, clock, this.ranges, this.counts,
                this.notifications, environment.logger());
        this.punishmentService = new SakuraPunishmentService(this.lifecycle,
                this.executors.worker(), clock, this.config, this.scopeService, this.punishments,
                new PunishmentFactory(this.scopeService, this.config, this.players, this.platform,
                        clock, this.templates),
                mutes, this.enforcer, authorization, this.limits, this.exemption,
                this.events, this.sync, this.displayIds, this.templates,
                this.templateRepository, templateActions, this.presence,
                environment.logger());
        this.playerData = new SakuraPlayerDataService(new PlayerDataRepository(this.storage,
                new PunishmentMapper(this.displayIds::display)), this.players, audit,
                this.allowList, mutes, this.counts, this.names, authorization, this.sync,
                this.events, clock);
        this.resetService = new ResetService(new PunishmentResetRepository(this.storage), mutes,
                this.ranges, this.counts, this.sync, clock, environment.logger());
        this.syncReceiver = new SyncReceiver(this.punishments, this.enforcer, mutes, this.counts,
                this.scopeService, this.platform, this.notifications, this.config, clock,
                this.allowList, this.templates, this.lockdowns,
                this.settingsService, this.messageTemplates,
                this.playerData, this.ranges, this.displayIds, environment.logger());
        this.sweeper = new ExpirySweeper(lease,
                new AuditRetention(audit, this.config, clock, environment.logger()),
                new AddressSweep(new AddressRepository(this.storage), clock,
                        environment.logger()),
                this.punishments, mutes, this.enforcer,
                this.sync, this.events, this.executors, this.platform, clock,
                environment.logger());
        this.altAutoBans = new AltAutoBans(this.config, this.altService, this.allowList,
                this.punishmentService, this.exemption, this.meta, this.events,
                this.notifications, this.sync, clock, environment.logger());
        this.loginGate = new LoginGate(this.lifecycle, this.config, this.scopeService,
                this.punishments, this.players, this.names, mutes, this.enforcementMessages,
                this.notifications, this.events, clock, this.altService, this.ranges,
                this.enforcer, this.lockdowns, this.altAutoBans, this.counts, this.geoip,
                this.allowList, this.permissions, this.presence, environment.logger());
        this.chatGate = new ChatGate(mutes, new CommandBlacklist(this.config),
                this.enforcementMessages, this.notifications, this.events, clock,
                environment.logger());

        final ImportRepository importRepository = new ImportRepository(this.storage, this.hasher);
        this.imports = new ImportJobs(ImportSources.standard(),
                new ImportRunner(importRepository, clock, environment.logger()),
                new SelfImport(importRepository, environment.logger()), importRepository,
                lease, this.config, this.sync, this.syncReceiver, this.executors.worker(),
                clock, environment.logger());

        this.placeholderValues = new PlaceholderValues(mutes, this.counts, this.formats,
                this.messages, this.platform, clock);
        this.placeholderBridges = new PlaceholderBridges(environment.logger());

        final CommandRegistrar registrar = new CommandRegistrar(this.config, this.messages);
        final CommandRunner runner =
                new CommandRunner(this.lifecycle, this.messages, environment.logger());
        final Replies replies =
                new Replies(runner, this.placeholders, this.names, this.config, clock,
                        this.messages, this.counts, this.geoip);
        final TargetParser targetParser =
                new TargetParser(this.platform, this.names, this.lifecycle, this.displayIds);
        final ScopeParser scopeParser = new ScopeParser(this.scopeService);
        final PunishFlags flags = new PunishFlags(scopeParser);
        final ConfirmationTracker confirmations = new ConfirmationTracker(clock);
        final ScopeAccess scopeAccess = new ScopeAccess(this.config);
        final Pager pager = new Pager(runner, replies, clock);
        final AuditLines auditLines = new AuditLines(registrar, runner, replies,
                this.placeholders, this.formats, this.displayIds, this.names);
        this.commands = new SakuraCommands(List.of(
                new PunishCommands(registrar, runner, replies, flags, targetParser,
                        targets, this.punishmentService, this.names, this.config,
                        this.scopeService, scopeAccess, this.templates, this.altAutoBans,
                        this.registry),
                new LadderCommands(registrar, runner, replies, flags, targetParser,
                        targets, this.punishmentService, this.names, this.scopeService,
                        scopeAccess, this.templates, this.registry),
                new RevokeCommands(registrar, runner, replies, flags, targetParser,
                        targets, this.punishmentService, this.scopeService, scopeAccess),
                new CheckCommands(registrar, runner, replies, pager, targetParser,
                        targets, this.punishmentService, this.config),
                new HistoryCommands(registrar, runner, pager, targetParser, targets,
                        this.punishmentService),
                new AltCommands(registrar, runner, pager, replies, this.formats, targetParser,
                        targets, this.players, clock, this.altService, this.platform,
                        this.config, this.geoip),
                new GeoIpCommands(registrar, runner, replies, targetParser, targets,
                        this.geoip),
                new AllowCommands(registrar, runner, replies, this.formats, targetParser,
                        targets, this.allowList, this.names, this.placeholders),
                new TemplateCommands(registrar, runner, this.templates, templateFiles,
                        confirmations, this.executors.worker(), clock, targetParser, targets,
                        scopeParser),
                new EditCommands(registrar, runner, replies, this.placeholders, this.formats,
                        auditLines, this.punishmentService, audit, this.displayIds, scopeParser,
                        confirmations, clock),
                new AuditCommands(registrar, runner, replies, auditLines, pager, targetParser,
                        targets, audit, this.displayIds, this.templates,
                        environment.dataDirectory(), this.executors.worker(), clock),
                new PrivacyCommands(registrar, runner, targetParser, targets, this.playerData,
                        confirmations, environment.dataDirectory(), this.executors.worker(),
                        clock),
                new AdminCommands(registrar, runner, replies, this.placeholders, this.formats,
                        flags, targetParser, targets, this.punishmentService,
                        this.punishments, this.lockdowns, this.scopeService, this.config,
                        this.messages, this.platform, confirmations, this.settingsService,
                        this.messageTemplates, this.registry, this.executors.worker(), clock,
                        this.altAutoBans, environment.logger()),
                new OverrideCommands(registrar, runner, this.settingsService,
                        this.messageTemplates, confirmations, scopeParser, this.registry),
                new EditorCommands(registrar, runner, this.editor, this.editorWatcher,
                        this.editorLines, this.formats),
                new ImportCommands(registrar, runner, this.imports, confirmations,
                        this.platform),
                new MaintenanceCommands(registrar, runner, flags, this.resetService,
                        this.players, this.names, this.scopeService, confirmations, clock)),
                registrar, runner, this.messages);
    }

    CoreEnvironment environment() {
        return this.environment;
    }

    InstantSource clock() {
        return this.clock;
    }

    Lifecycle lifecycle() {
        return this.lifecycle;
    }

    LatePlatform platform() {
        return this.platform;
    }

    SakuraExecutors executors() {
        return this.executors;
    }

    ConfigService config() {
        return this.config;
    }

    MessageService messages() {
        return this.messages;
    }

    StorageService storage() {
        return this.storage;
    }

    AddressHasher hasher() {
        return this.hasher;
    }

    DatabaseClock databaseClock() {
        return this.databaseClock;
    }

    DisplayIdCodec displayIds() {
        return this.displayIds;
    }

    MetaRepository meta() {
        return this.meta;
    }

    PlayerRepository players() {
        return this.players;
    }

    ScopeRepository scopes() {
        return this.scopes;
    }

    PunishmentRepository punishments() {
        return this.punishments;
    }

    SakuraIntegrationRegistry integrations() {
        return this.integrations;
    }

    SakuraEventBus events() {
        return this.events;
    }

    NameCache names() {
        return this.names;
    }

    ActiveRangeCache ranges() {
        return this.ranges;
    }

    AltService altService() {
        return this.altService;
    }

    SakuraAllowListService allowList() {
        return this.allowList;
    }

    SyncService sync() {
        return this.sync;
    }

    SyncReceiver syncReceiver() {
        return this.syncReceiver;
    }

    SakuraScopeService scopeService() {
        return this.scopeService;
    }

    SakuraTemplateService templates() {
        return this.templates;
    }

    WarningActions warningActions() {
        return this.warningActions;
    }

    SakuraSettingsService settingsService() {
        return this.settingsService;
    }

    InstanceRegistry registry() {
        return this.registry;
    }

    OnlinePresence presence() {
        return this.presence;
    }

    EditorClient editorClient() {
        return this.editorClient;
    }

    EditorService editor() {
        return this.editor;
    }

    EditorWatcher editorWatcher() {
        return this.editorWatcher;
    }

    SakuraMessageTemplateService messageTemplates() {
        return this.messageTemplates;
    }

    SakuraPlayerDataService playerData() {
        return this.playerData;
    }

    SakuraMessageFormatter formatter() {
        return new SakuraMessageFormatter(this.enforcementMessages, this.formats);
    }

    WebhookService webhooks() {
        return this.webhooks;
    }

    LockdownService lockdowns() {
        return this.lockdowns;
    }

    NotificationService notifications() {
        return this.notifications;
    }

    AltAutoBans altAutoBans() {
        return this.altAutoBans;
    }

    SakuraPunishmentService punishmentService() {
        return this.punishmentService;
    }

    PermissionService permissions() {
        return this.permissions;
    }

    ExpirySweeper sweeper() {
        return this.sweeper;
    }

    LoginGate loginGate() {
        return this.loginGate;
    }

    ChatGate chatGate() {
        return this.chatGate;
    }

    SakuraCommands commands() {
        return this.commands;
    }

    PunishmentCounts counts() {
        return this.counts;
    }

    PlaceholderValues placeholderValues() {
        return this.placeholderValues;
    }

    PlaceholderBridges placeholderBridges() {
        return this.placeholderBridges;
    }

    GeoIpService geoip() {
        return this.geoip;
    }

    private TemplateGuard templateGuard() {
        return this.templates;
    }

}
