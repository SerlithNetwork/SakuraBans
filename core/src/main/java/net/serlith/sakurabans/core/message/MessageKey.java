package net.serlith.sakurabans.core.message;

import com.google.common.base.Preconditions;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public record MessageKey(String key, @Nullable MessageKey fallback) {

    public static final MessageKey PLUGIN = new MessageKey("plugin");
    public static final MessageKey PREFIX = new MessageKey("prefix");
    public static final MessageKey PALETTE_MAIN = new MessageKey("palette.main");
    public static final MessageKey PALETTE_ACCENT = new MessageKey("palette.accent");
    public static final MessageKey PALETTE_HIGHLIGHT = new MessageKey("palette.highlight");
    public static final MessageKey PALETTE_DANGER = new MessageKey("palette.danger");

    public static final MessageKey ERROR_INTERNAL = new MessageKey("error.internal");
    public static final MessageKey ERROR_DATABASE_TIMEOUT =
            new MessageKey("error.database-timeout");
    public static final MessageKey ERROR_NOT_READY = new MessageKey("error.not-ready");
    public static final MessageKey ERROR_NO_PERMISSION = new MessageKey("error.no-permission");

    public static final MessageKey OPERATOR_CONSOLE = new MessageKey("operator.console");
    public static final MessageKey SOURCE_RCON = new MessageKey("source.rcon");

    public static final MessageKey TYPE_BAN = new MessageKey("type.ban");
    public static final MessageKey TYPE_MUTE = new MessageKey("type.mute");
    public static final MessageKey TYPE_WARN = new MessageKey("type.warn");
    public static final MessageKey TYPE_KICK = new MessageKey("type.kick");
    public static final MessageKey TYPE_IPBAN = new MessageKey("type.ipban");
    public static final MessageKey TYPE_IPMUTE = new MessageKey("type.ipmute");

    public static final MessageKey SCOPE_GLOBAL = new MessageKey("scope.global");
    public static final MessageKey SCOPE_SERVER = new MessageKey("scope.server");
    public static final MessageKey SCOPE_CATEGORY = new MessageKey("scope.category");

    public static final MessageKey TIME_PERMANENT = new MessageKey("time.permanent");
    public static final MessageKey TIME_NEVER = new MessageKey("time.never");
    public static final MessageKey TIME_SEPARATOR = new MessageKey("time.separator");
    public static final MessageKey TIME_LAST_SEPARATOR = new MessageKey("time.last-separator");
    public static final MessageKey TIME_SECOND = new MessageKey("time.second");
    public static final MessageKey TIME_SECONDS = new MessageKey("time.seconds");
    public static final MessageKey TIME_MINUTE = new MessageKey("time.minute");
    public static final MessageKey TIME_MINUTES = new MessageKey("time.minutes");
    public static final MessageKey TIME_HOUR = new MessageKey("time.hour");
    public static final MessageKey TIME_HOURS = new MessageKey("time.hours");
    public static final MessageKey TIME_DAY = new MessageKey("time.day");
    public static final MessageKey TIME_DAYS = new MessageKey("time.days");
    public static final MessageKey TIME_YEAR = new MessageKey("time.year");
    public static final MessageKey TIME_YEARS = new MessageKey("time.years");

    public static final MessageKey SCREEN_BAN = new MessageKey("screen.ban");
    public static final MessageKey SCREEN_BAN_TEMPORARY = new MessageKey("screen.ban-temporary");
    public static final MessageKey SCREEN_IPBAN = new MessageKey("screen.ipban");
    public static final MessageKey SCREEN_IPBAN_TEMPORARY =
            new MessageKey("screen.ipban-temporary");
    public static final MessageKey SCREEN_KICK = new MessageKey("screen.kick");
    public static final MessageKey SCREEN_KICK_UNRECORDED =
            new MessageKey("screen.kick-unrecorded");
    public static final MessageKey SCREEN_CHECK_FAILED = new MessageKey("screen.check-failed");

    public static final MessageKey VICTIM_BANNED_ADMITTED =
            new MessageKey("victim.banned-admitted");
    public static final MessageKey VICTIM_BANNED_ADMITTED_TEMPORARY =
            new MessageKey("victim.banned-admitted-temporary");
    public static final MessageKey VICTIM_MUTED = new MessageKey("victim.muted");
    public static final MessageKey VICTIM_MUTED_TEMPORARY =
            new MessageKey("victim.muted-temporary");
    public static final MessageKey VICTIM_WARNED = new MessageKey("victim.warned");
    public static final MessageKey DIALOG_MUTED_TITLE = new MessageKey("dialog.muted-title");
    public static final MessageKey DIALOG_WARNED_TITLE = new MessageKey("dialog.warned-title");
    public static final MessageKey DIALOG_CLOSE = new MessageKey("dialog.close");
    public static final MessageKey DIALOG_MUTED = new MessageKey("dialog.muted");
    public static final MessageKey DIALOG_MUTED_TEMPORARY =
            new MessageKey("dialog.muted-temporary");
    public static final MessageKey DIALOG_WARNED = new MessageKey("dialog.warned");

    public static final MessageKey CHAT_MUTED = new MessageKey("chat.muted");
    public static final MessageKey CHAT_MUTED_TEMPORARY = new MessageKey("chat.muted-temporary");
    public static final MessageKey CHAT_COMMAND_MUTED = new MessageKey("chat.command-muted");
    public static final MessageKey CHAT_LOADING = new MessageKey("chat.loading");
    public static final MessageKey CHAT_SHADOW_ECHO = new MessageKey("chat.shadow-echo");

    public static final MessageKey NOTIFY_SILENT_TAG = new MessageKey("notify.silent-tag");
    public static final MessageKey NOTIFY_HIDDEN_TAG = new MessageKey("notify.hidden-tag");
    public static final MessageKey NOTIFY_BAN = new MessageKey("notify.ban");
    public static final MessageKey NOTIFY_ALTS_AUTO_BANNED =
            new MessageKey("notify.alts-auto-banned");
    public static final MessageKey NOTIFY_MUTE = new MessageKey("notify.mute");
    public static final MessageKey NOTIFY_WARN = new MessageKey("notify.warn");
    public static final MessageKey NOTIFY_KICK = new MessageKey("notify.kick");
    public static final MessageKey NOTIFY_UNBAN = new MessageKey("notify.unban");
    public static final MessageKey NOTIFY_UNMUTE = new MessageKey("notify.unmute");
    public static final MessageKey NOTIFY_UNWARN = new MessageKey("notify.unwarn");
    public static final MessageKey NOTIFY_REVOKE_REASON_SUFFIX =
            new MessageKey("notify.revoke-reason-suffix");
    public static final MessageKey NOTIFY_ATTEMPT_JOIN = new MessageKey("notify.attempt-join");
    public static final MessageKey NOTIFY_ATTEMPT_CHAT = new MessageKey("notify.attempt-chat");
    public static final MessageKey NOTIFY_ATTEMPT_GEOIP = new MessageKey("notify.attempt-geoip");

    public static final MessageKey BROADCAST_BAN = new MessageKey("broadcast.ban");
    public static final MessageKey BROADCAST_MUTE = new MessageKey("broadcast.mute");
    public static final MessageKey BROADCAST_WARN = new MessageKey("broadcast.warn");
    public static final MessageKey BROADCAST_KICK = new MessageKey("broadcast.kick");
    public static final MessageKey BROADCAST_UNBAN = new MessageKey("broadcast.unban");
    public static final MessageKey BROADCAST_UNMUTE = new MessageKey("broadcast.unmute");
    public static final MessageKey BROADCAST_UNWARN = new MessageKey("broadcast.unwarn");

    public static final MessageKey COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_BOOLEAN =
            new MessageKey("command.caption.argument.parse.failure.boolean");
    public static final MessageKey COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_NUMBER =
            new MessageKey("command.caption.argument.parse.failure.number");
    public static final MessageKey COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_CHAR =
            new MessageKey("command.caption.argument.parse.failure.char");
    public static final MessageKey COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_STRING =
            new MessageKey("command.caption.argument.parse.failure.string");
    public static final MessageKey COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_UUID =
            new MessageKey("command.caption.argument.parse.failure.uuid");
    public static final MessageKey COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_ENUM =
            new MessageKey("command.caption.argument.parse.failure.enum");
    public static final MessageKey COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_REGEX =
            new MessageKey("command.caption.argument.parse.failure.regex");
    public static final MessageKey COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_FLAG_UNKNOWN =
            new MessageKey("command.caption.argument.parse.failure.flag.unknown");
    public static final MessageKey COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_FLAG_DUPLICATE_FLAG =
            new MessageKey("command.caption.argument.parse.failure.flag.duplicate-flag");
    public static final MessageKey COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_FLAG_NO_FLAG_STARTED =
            new MessageKey("command.caption.argument.parse.failure.flag.no-flag-started");
    public static final MessageKey COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_FLAG_MISSING_ARGUMENT =
            new MessageKey("command.caption.argument.parse.failure.flag.missing-argument");
    public static final MessageKey COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_FLAG_NO_PERMISSION =
            new MessageKey("command.caption.argument.parse.failure.flag.no-permission");
    public static final MessageKey COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_COLOR =
            new MessageKey("command.caption.argument.parse.failure.color");
    public static final MessageKey COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_DURATION =
            new MessageKey("command.caption.argument.parse.failure.duration");
    public static final MessageKey COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_AGGREGATE_MISSING =
            new MessageKey("command.caption.argument.parse.failure.aggregate.missing");
    public static final MessageKey COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_EITHER =
            new MessageKey("command.caption.argument.parse.failure.either");
    public static final MessageKey COMMAND_CAPTION_EXCEPTION_UNEXPECTED =
            new MessageKey("command.caption.exception.unexpected");
    public static final MessageKey COMMAND_CAPTION_EXCEPTION_INVALID_ARGUMENT =
            new MessageKey("command.caption.exception.invalid-argument");
    public static final MessageKey COMMAND_CAPTION_EXCEPTION_NO_SUCH_COMMAND =
            new MessageKey("command.caption.exception.no-such-command");
    public static final MessageKey COMMAND_CAPTION_EXCEPTION_NO_PERMISSION =
            new MessageKey("command.caption.exception.no-permission");
    public static final MessageKey COMMAND_CAPTION_EXCEPTION_INVALID_SENDER =
            new MessageKey("command.caption.exception.invalid-sender");
    public static final MessageKey COMMAND_CAPTION_EXCEPTION_INVALID_SENDER_LIST =
            new MessageKey("command.caption.exception.invalid-sender-list");
    public static final MessageKey COMMAND_CAPTION_EXCEPTION_INVALID_SYNTAX =
            new MessageKey("command.caption.exception.invalid-syntax");
    public static final MessageKey COMMAND_CAPTION_SAKURABANS_TARGET =
            new MessageKey("command.caption.sakurabans.target");
    public static final MessageKey COMMAND_CAPTION_SAKURABANS_TARGET_DASH =
            new MessageKey("command.caption.sakurabans.target-dash");
    public static final MessageKey COMMAND_CAPTION_SAKURABANS_DURATION =
            new MessageKey("command.caption.sakurabans.duration");
    public static final MessageKey COMMAND_CAPTION_SAKURABANS_SCOPE =
            new MessageKey("command.caption.sakurabans.scope");
    public static final MessageKey COMMAND_CAPTION_SAKURABANS_QUOTE =
            new MessageKey("command.caption.sakurabans.quote");
    public static final MessageKey COMMAND_DESCRIPTION_SAKURABANS =
            new MessageKey("command.description.sakurabans");
    public static final MessageKey COMMAND_DESCRIPTION_BAN =
            new MessageKey("command.description.ban");
    public static final MessageKey COMMAND_DESCRIPTION_TEMPBAN =
            new MessageKey("command.description.tempban");
    public static final MessageKey COMMAND_DESCRIPTION_IPBAN =
            new MessageKey("command.description.ipban");
    public static final MessageKey COMMAND_DESCRIPTION_MUTE =
            new MessageKey("command.description.mute");
    public static final MessageKey COMMAND_DESCRIPTION_TEMPMUTE =
            new MessageKey("command.description.tempmute");
    public static final MessageKey COMMAND_DESCRIPTION_IPMUTE =
            new MessageKey("command.description.ipmute");
    public static final MessageKey COMMAND_DESCRIPTION_WARN =
            new MessageKey("command.description.warn");
    public static final MessageKey COMMAND_DESCRIPTION_KICK =
            new MessageKey("command.description.kick");
    public static final MessageKey COMMAND_DESCRIPTION_UNBAN =
            new MessageKey("command.description.unban");
    public static final MessageKey COMMAND_DESCRIPTION_PARDON =
            new MessageKey("command.description.pardon");
    public static final MessageKey COMMAND_DESCRIPTION_ALLOW =
            new MessageKey("command.description.allow");
    public static final MessageKey COMMAND_DESCRIPTION_TEMPLATES =
            new MessageKey("command.description.templates");
    public static final MessageKey COMMAND_DESCRIPTION_UNLINK =
            new MessageKey("command.description.unlink");
    public static final MessageKey COMMAND_DESCRIPTION_PUNISH =
            new MessageKey("command.description.punish");
    public static final MessageKey COMMAND_DESCRIPTION_UNMUTE =
            new MessageKey("command.description.unmute");
    public static final MessageKey COMMAND_DESCRIPTION_UNWARN =
            new MessageKey("command.description.unwarn");
    public static final MessageKey COMMAND_DESCRIPTION_CHECKBAN =
            new MessageKey("command.description.checkban");
    public static final MessageKey COMMAND_DESCRIPTION_CHECKMUTE =
            new MessageKey("command.description.checkmute");
    public static final MessageKey COMMAND_DESCRIPTION_CHECKWARN =
            new MessageKey("command.description.checkwarn");
    public static final MessageKey COMMAND_DESCRIPTION_HISTORY =
            new MessageKey("command.description.history");
    public static final MessageKey COMMAND_DESCRIPTION_STAFFHISTORY =
            new MessageKey("command.description.staffhistory");
    public static final MessageKey COMMAND_DESCRIPTION_WARNS =
            new MessageKey("command.description.warns");
    public static final MessageKey COMMAND_DESCRIPTION_BANLIST =
            new MessageKey("command.description.banlist");
    public static final MessageKey COMMAND_DESCRIPTION_MUTELIST =
            new MessageKey("command.description.mutelist");
    public static final MessageKey COMMAND_DESCRIPTION_WARNLIST =
            new MessageKey("command.description.warnlist");
    public static final MessageKey COMMAND_DESCRIPTION_ALTS =
            new MessageKey("command.description.alts");
    public static final MessageKey COMMAND_DESCRIPTION_IPHISTORY =
            new MessageKey("command.description.iphistory");
    public static final MessageKey COMMAND_DESCRIPTION_NAMEHISTORY =
            new MessageKey("command.description.namehistory");
    public static final MessageKey COMMAND_DESCRIPTION_LASTUUID =
            new MessageKey("command.description.lastuuid");
    public static final MessageKey COMMAND_INVALID = new MessageKey("command.invalid");
    public static final MessageKey COMMAND_UNKNOWN_TARGET =
            new MessageKey("command.unknown-target");
    public static final MessageKey COMMAND_VISIBILITY_CONFLICT =
            new MessageKey("command.visibility-conflict");
    public static final MessageKey COMMAND_OVERRIDE_CONFLICT =
            new MessageKey("command.override-conflict");
    public static final MessageKey COMMAND_ID_NOT_ALLOWED =
            new MessageKey("command.id-not-allowed");
    public static final MessageKey COMMAND_RANGE_NO_PERMISSION =
            new MessageKey("command.range-no-permission");
    public static final MessageKey COMMAND_RANGE_SINGLE_ADDRESS =
            new MessageKey("command.range-single-address");
    public static final MessageKey COMMAND_NO_ADDRESS = new MessageKey("command.no-address");
    public static final MessageKey COMMAND_ADDRESS_NO_PERMISSION =
            new MessageKey("command.address-no-permission");
    public static final MessageKey COMMAND_SCOPE_NO_PERMISSION =
            new MessageKey("command.scope-no-permission");
    public static final MessageKey COMMAND_SCOPE_DEFAULT_NO_PERMISSION =
            new MessageKey("command.scope-default-no-permission");
    public static final MessageKey COMMAND_SCOPE_INVALID_NAME =
            new MessageKey("command.scope-invalid-name");
    public static final MessageKey COMMAND_SCOPE_UNKNOWN_SERVER =
            new MessageKey("command.scope-unknown-server");
    public static final MessageKey COMMAND_SCOPE_UNKNOWN_CATEGORY =
            new MessageKey("command.scope-unknown-category");
    public static final MessageKey COMMAND_SENDER_NEEDS_NAME =
            new MessageKey("command.sender-needs-name");
    public static final MessageKey COMMAND_PLAYERS_ONLY = new MessageKey("command.players-only");
    public static final MessageKey COMMAND_PLAYER_REQUIRED =
            new MessageKey("command.player-required");
    public static final MessageKey PUNISH_BAN = new MessageKey("punish.ban");
    public static final MessageKey PUNISH_MUTE = new MessageKey("punish.mute");
    public static final MessageKey PUNISH_WARN = new MessageKey("punish.warn");
    public static final MessageKey PUNISH_KICK = new MessageKey("punish.kick");
    public static final MessageKey PUNISH_REPLACED = new MessageKey("punish.replaced");
    public static final MessageKey PUNISH_SHORTENED = new MessageKey("punish.shortened");
    public static final MessageKey PUNISH_KICK_UNRECORDED =
            new MessageKey("punish.kick-unrecorded");
    public static final MessageKey PUNISH_FAILURE_UNRECORDED_OPTIONS =
            new MessageKey("punish.failure.unrecorded-options");
    public static final MessageKey PUNISH_FAILURE_UNRECORDED_PLAYER =
            new MessageKey("punish.failure.unrecorded-player");
    public static final MessageKey PUNISH_ACTIONS_ONLY = new MessageKey("punish.actions-only");
    public static final MessageKey PUNISH_FAILURE_ALREADY_PUNISHED =
            new MessageKey("punish.failure.already-punished");
    public static final MessageKey PUNISH_FAILURE_EXEMPT = new MessageKey("punish.failure.exempt");
    public static final MessageKey PUNISH_FAILURE_NOT_ONLINE =
            new MessageKey("punish.failure.not-online");
    public static final MessageKey PUNISH_FAILURE_CANCELLED =
            new MessageKey("punish.failure.cancelled");
    public static final MessageKey PUNISH_FAILURE_LIMIT_EXCEEDED =
            new MessageKey("punish.failure.limit-exceeded");
    public static final MessageKey PUNISH_FAILURE_NOT_LONGER =
            new MessageKey("punish.failure.not-longer");
    public static final MessageKey PUNISH_FAILURE_COOLDOWN =
            new MessageKey("punish.failure.cooldown");
    public static final MessageKey PUNISH_FAILURE_REASON_REQUIRED =
            new MessageKey("punish.failure.reason-required");
    public static final MessageKey PUNISH_FAILURE_TEMPLATE_REQUIRED =
            new MessageKey("punish.failure.template-required");
    public static final MessageKey PUNISH_FAILURE_NO_TEMPLATE =
            new MessageKey("punish.failure.no-template");
    public static final MessageKey PUNISH_FAILURE_TEMPLATE_NO_PERMISSION =
            new MessageKey("punish.failure.template-no-permission");
    public static final MessageKey PUNISH_FAILURE_TEMPLATE_TYPE =
            new MessageKey("punish.failure.template-type");
    public static final MessageKey PUNISH_FAILURE_UNKNOWN_TEMPLATE =
            new MessageKey("punish.failure.unknown-template");
    public static final MessageKey PUNISH_FAILURE_TEMPLATE_TYPE_MISMATCH =
            new MessageKey("punish.failure.template-type-mismatch");
    public static final MessageKey PUNISH_FAILURE_TEMPLATE_VICTIM_MISMATCH =
            new MessageKey("punish.failure.template-victim-mismatch");
    public static final MessageKey PUNISH_FAILURE_TEMPLATE_ADDRESS =
            new MessageKey("punish.failure.template-address");
    public static final MessageKey PUNISH_FAILURE_TEMPLATE_ACCOUNT =
            new MessageKey("punish.failure.template-account");
    public static final MessageKey PUNISH_FAILURE_LADDER_STEP_ACCOUNT =
            new MessageKey("punish.failure.ladder-step-account");
    public static final MessageKey PUNISH_FAILURE_TEMPLATE_LADDER =
            new MessageKey("punish.failure.template-ladder");
    public static final MessageKey PUNISH_FAILURE_TEMPLATE_DURATION =
            new MessageKey("punish.failure.template-duration");
    public static final MessageKey PUNISH_FAILURE_NO_LADDER =
            new MessageKey("punish.failure.no-ladder");
    public static final MessageKey PUNISH_FAILURE_NOT_A_LADDER =
            new MessageKey("punish.failure.not-a-ladder");
    public static final MessageKey PUNISH_FAILURE_FORBIDDEN =
            new MessageKey("punish.failure.forbidden");
    public static final MessageKey PUNISH_FAILURE_TEMPLATE_PROTECTED =
            new MessageKey("punish.failure.template-protected");
    public static final MessageKey PUNISH_FAILURE_PROTECTED =
            new MessageKey("punish.failure.protected");
    public static final MessageKey REVOKE_BAN = new MessageKey("revoke.ban");
    public static final MessageKey REVOKE_MUTE = new MessageKey("revoke.mute");
    public static final MessageKey REVOKE_WARN = new MessageKey("revoke.warn");
    public static final MessageKey REVOKE_REASON_SUFFIX = new MessageKey("revoke.reason-suffix");
    public static final MessageKey REVOKE_FAILURE_NOT_FOUND =
            new MessageKey("revoke.failure.not-found");
    public static final MessageKey REVOKE_FAILURE_NOT_OWN =
            new MessageKey("revoke.failure.not-own");
    public static final MessageKey REVOKE_FAILURE_EXEMPT = new MessageKey("revoke.failure.exempt");
    public static final MessageKey REVOKE_FAILURE_CANCELLED =
            new MessageKey("revoke.failure.cancelled");
    public static final MessageKey REVOKE_FAILURE_REASON_REQUIRED =
            new MessageKey("revoke.failure.reason-required");
    public static final MessageKey REVOKE_FAILURE_FORBIDDEN =
            new MessageKey("revoke.failure.forbidden");
    public static final MessageKey REVOKE_FAILURE_TEMPLATE_PROTECTED =
            new MessageKey("revoke.failure.template-protected");
    public static final MessageKey REVOKE_FAILURE_SCOPE_NO_PERMISSION =
            new MessageKey("revoke.failure.scope-no-permission");
    public static final MessageKey REVOKE_SKIPPED_SCOPES = new MessageKey("revoke.skipped-scopes");
    public static final MessageKey REVOKE_FAILURE_DELETE_CONFLICT =
            new MessageKey("revoke.failure.delete-conflict");
    public static final MessageKey REVOKE_DELETE_CONFIRM = new MessageKey("revoke.delete.confirm");
    public static final MessageKey REVOKE_DELETE_DONE = new MessageKey("revoke.delete.done");
    public static final MessageKey REVOKE_FAILURE_WRONG_TYPE =
            new MessageKey("revoke.failure.wrong-type");
    public static final MessageKey CHECK_NONE = new MessageKey("check.none");
    public static final MessageKey CHECK_HEADER = new MessageKey("check.header");
    public static final MessageKey CHECK_DETAIL = new MessageKey("check.detail");
    public static final MessageKey HISTORY_HEADER = new MessageKey("history.header");
    public static final MessageKey STAFFHISTORY_HEADER = new MessageKey("staffhistory.header");
    public static final MessageKey WARNS_HEADER = new MessageKey("warns.header");
    public static final MessageKey LIST_HEADER_BANLIST = new MessageKey("list.header.banlist");
    public static final MessageKey LIST_HEADER_MUTELIST = new MessageKey("list.header.mutelist");
    public static final MessageKey LIST_HEADER_WARNLIST = new MessageKey("list.header.warnlist");
    public static final MessageKey LIST_ENTRY = new MessageKey("list.entry");
    public static final MessageKey LIST_ENTRY_INSTANT = new MessageKey("list.entry-instant");
    public static final MessageKey LIST_EMPTY = new MessageKey("list.empty");
    public static final MessageKey LIST_NO_SUCH_PAGE = new MessageKey("list.no-such-page");
    public static final MessageKey LIST_FOOTER = new MessageKey("list.footer");
    public static final MessageKey LIST_PREVIOUS = new MessageKey("list.previous");
    public static final MessageKey LIST_NEXT = new MessageKey("list.next");
    public static final MessageKey LIST_ARROW_DISABLED = new MessageKey("list.arrow-disabled");
    public static final MessageKey LIST_STATUS_ACTIVE = new MessageKey("list.status.active");
    public static final MessageKey LIST_STATUS_EXPIRED = new MessageKey("list.status.expired");
    public static final MessageKey LIST_STATUS_ENDED = new MessageKey("list.status.ended");
    public static final MessageKey LIST_STATUS_INSTANT = new MessageKey("list.status.instant");
    public static final MessageKey ALTS_NONE = new MessageKey("alts.none");
    public static final MessageKey ALTS_HEADER = new MessageKey("alts.header");
    public static final MessageKey ALTS_ENTRY = new MessageKey("alts.entry");
    public static final MessageKey ALTS_ONLINE = new MessageKey("alts.online");
    public static final MessageKey ALTS_ADDRESS_NONE = new MessageKey("alts.address-none");
    public static final MessageKey ALTS_ADDRESS_HEADER = new MessageKey("alts.address-header");
    public static final MessageKey IPHISTORY_NONE = new MessageKey("iphistory.none");
    public static final MessageKey IPHISTORY_HEADER = new MessageKey("iphistory.header");
    public static final MessageKey IPHISTORY_ENTRY = new MessageKey("iphistory.entry");
    public static final MessageKey NAMEHISTORY_NONE = new MessageKey("namehistory.none");
    public static final MessageKey NAMEHISTORY_HEADER = new MessageKey("namehistory.header");
    public static final MessageKey NAMEHISTORY_ENTRY = new MessageKey("namehistory.entry");
    public static final MessageKey LASTUUID_RESULT = new MessageKey("lastuuid.result");
    public static final MessageKey LASTUUID_NONE = new MessageKey("lastuuid.none");

    public static final MessageKey ALLOW_ADDED = new MessageKey("allow.added");
    public static final MessageKey ALLOW_ALREADY = new MessageKey("allow.already");
    public static final MessageKey ALLOW_REMOVED = new MessageKey("allow.removed");
    public static final MessageKey ALLOW_NOT_LISTED = new MessageKey("allow.not-listed");
    public static final MessageKey ALLOW_CHECK_LISTED = new MessageKey("allow.check.listed");
    public static final MessageKey ALLOW_TARGET = new MessageKey("allow.target");
    public static final MessageKey ALLOW_LIST_EMPTY = new MessageKey("allow.list.empty");
    public static final MessageKey ALLOW_LIST_HEADER = new MessageKey("allow.list.header");
    public static final MessageKey ALLOW_LIST_ENTRY = new MessageKey("allow.list.entry");
    public static final MessageKey UNLINK_DONE = new MessageKey("unlink.done");
    public static final MessageKey UNLINK_NONE = new MessageKey("unlink.none");
    public static final MessageKey UNLINK_NOT_ADDRESS = new MessageKey("unlink.not-address");

    public static final MessageKey NOTIFY_ALTS_JOIN = new MessageKey("notify.alts.join");
    public static final MessageKey NOTIFY_ALTS_NAME = new MessageKey("notify.alts.name");
    public static final MessageKey NOTIFY_ALTS_PUNISHED_NAME =
            new MessageKey("notify.alts.punished-name");

    public static final MessageKey ALTS_PUNISHED = new MessageKey("alts.punished");
    public static final MessageKey IPREPORT_NONE = new MessageKey("ipreport.none");
    public static final MessageKey IPREPORT_HEADER = new MessageKey("ipreport.header");
    public static final MessageKey IPREPORT_ENTRY = new MessageKey("ipreport.entry");
    public static final MessageKey IPREPORT_OFFLINE = new MessageKey("ipreport.offline");
    public static final MessageKey COMMAND_DESCRIPTION_IPREPORT =
            new MessageKey("command.description.ipreport");

    public static final MessageKey TEMPLATES_LIST_EMPTY = new MessageKey("templates.list.empty");
    public static final MessageKey TEMPLATES_LIST_HEADER =
            new MessageKey("templates.list.header");
    public static final MessageKey TEMPLATES_LIST_ENTRY = new MessageKey("templates.list.entry");
    public static final MessageKey TEMPLATES_LIST_VARIANTS =
            new MessageKey("templates.list.variants");
    public static final MessageKey TEMPLATES_LIST_HEADER_SCOPE =
            new MessageKey("templates.list.header-scope");
    public static final MessageKey TEMPLATES_LIST_EMPTY_SCOPE =
            new MessageKey("templates.list.empty-scope");
    public static final MessageKey TEMPLATES_LIST_LADDER =
            new MessageKey("templates.list.ladder");
    public static final MessageKey TEMPLATES_IMPORT_CONFIRM =
            new MessageKey("templates.import.confirm");
    public static final MessageKey TEMPLATES_IMPORT_DONE = new MessageKey("templates.import.done");
    public static final MessageKey TEMPLATES_IMPORT_ERROR =
            new MessageKey("templates.import.error");
    public static final MessageKey TEMPLATES_EXPORT_DONE = new MessageKey("templates.export.done");
    public static final MessageKey TEMPLATES_RESET_CONFIRM =
            new MessageKey("templates.reset.confirm");
    public static final MessageKey TEMPLATES_RESET_DONE = new MessageKey("templates.reset.done");
    public static final MessageKey TEMPLATES_RESET_ALL = new MessageKey("templates.reset.all");
    public static final MessageKey TEMPLATES_RESET_EVERYONE_CONFIRM =
            new MessageKey("templates.reset.everyone-confirm");
    public static final MessageKey TEMPLATES_RESET_EVERYONE_DONE =
            new MessageKey("templates.reset.everyone-done");
    public static final MessageKey TEMPLATES_RESET_TARGET =
            new MessageKey("templates.reset.target");

    public static final MessageKey VICTIM_WARNED_AWAY = new MessageKey("victim.warned-away");
    public static final MessageKey VICTIM_UNMUTED = new MessageKey("victim.unmuted");
    public static final MessageKey VICTIM_UNWARNED = new MessageKey("victim.unwarned");
    public static final MessageKey VICTIM_REVOKE_REASON_SUFFIX =
            new MessageKey("victim.revoke-reason-suffix");

    public static final MessageKey COMMAND_DESCRIPTION_INFO =
            new MessageKey("command.description.info");
    public static final MessageKey COMMAND_DESCRIPTION_EDIT =
            new MessageKey("command.description.edit");
    public static final MessageKey COMMAND_DESCRIPTION_DELETE =
            new MessageKey("command.description.delete");
    public static final MessageKey COMMAND_DESCRIPTION_EVIDENCE =
            new MessageKey("command.description.evidence");
    public static final MessageKey COMMAND_NOT_AN_ID = new MessageKey("command.not-an-id");
    public static final MessageKey EDIT_DONE = new MessageKey("edit.done");
    public static final MessageKey EDIT_PERMANENT = new MessageKey("edit.permanent");
    public static final MessageKey EDIT_FAILURE_NOT_FOUND =
            new MessageKey("edit.failure.not-found");
    public static final MessageKey EDIT_FAILURE_NOT_ACTIVE =
            new MessageKey("edit.failure.not-active");
    public static final MessageKey EDIT_FAILURE_INVALID_EXPIRY =
            new MessageKey("edit.failure.invalid-expiry");
    public static final MessageKey EDIT_FAILURE_TOO_LONG =
            new MessageKey("edit.failure.too-long");
    public static final MessageKey PUNISH_FAILURE_ALREADY_PUNISHED_GENERIC =
            new MessageKey("punish.failure.already-punished-generic");
    public static final MessageKey EDIT_FAILURE_ALREADY_PUNISHED =
            new MessageKey("edit.failure.already-punished");
    public static final MessageKey EDIT_FAILURE_EXEMPT = new MessageKey("edit.failure.exempt");
    public static final MessageKey EDIT_FAILURE_CANCELLED =
            new MessageKey("edit.failure.cancelled");
    public static final MessageKey EDIT_FAILURE_EVIDENCE_ALREADY_ATTACHED =
            new MessageKey("edit.failure.evidence-already-attached");
    public static final MessageKey EDIT_FAILURE_EVIDENCE_NOT_ATTACHED =
            new MessageKey("edit.failure.evidence-not-attached");
    public static final MessageKey EDIT_FAILURE_FORBIDDEN =
            new MessageKey("edit.failure.forbidden");
    public static final MessageKey EDIT_FAILURE_TEMPLATE_PROTECTED =
            new MessageKey("edit.failure.template-protected");
    public static final MessageKey EDIT_FAILURE_ALREADY_VOIDED =
            new MessageKey("edit.failure.already-voided");
    public static final MessageKey EDIT_WHAT_REASON = new MessageKey("edit.what.reason");
    public static final MessageKey EDIT_WHAT_EXPIRY = new MessageKey("edit.what.expiry");
    public static final MessageKey EDIT_WHAT_SCOPE = new MessageKey("edit.what.scope");
    public static final MessageKey EDIT_WHAT_EVIDENCE_ADDED =
            new MessageKey("edit.what.evidence-added");
    public static final MessageKey EDIT_WHAT_EVIDENCE_REMOVED =
            new MessageKey("edit.what.evidence-removed");
    public static final MessageKey VOID_DONE = new MessageKey("void.done");
    public static final MessageKey DELETE_CONFIRM = new MessageKey("delete.confirm");
    public static final MessageKey DELETE_DONE = new MessageKey("delete.done");
    public static final MessageKey INFO_EVIDENCE = new MessageKey("info.evidence");
    public static final MessageKey INFO_ISSUED_ADDRESS = new MessageKey("info.issued-address");
    public static final MessageKey INFO_ADDRESS_DECAYED =
            new MessageKey("info.address-decayed");
    public static final MessageKey INFO_ENDED = new MessageKey("info.ended");
    public static final MessageKey INFO_ENDED_UNATTRIBUTED =
            new MessageKey("info.ended-unattributed");
    public static final MessageKey INFO_VOIDED = new MessageKey("info.voided");
    public static final MessageKey INFO_AUDIT_HEADER = new MessageKey("info.audit.header");
    public static final MessageKey INFO_AUDIT_ENTRY = new MessageKey("info.audit.entry");

    public static final MessageKey SCREEN_LOCKDOWN = new MessageKey("screen.lockdown");
    public static final MessageKey SCREEN_GEOIP = new MessageKey("screen.geoip");
    public static final MessageKey COMMAND_DESCRIPTION_GEOIP =
            new MessageKey("command.description.geoip");
    public static final MessageKey GEOIP_RESULT = new MessageKey("geoip.result");
    public static final MessageKey GEOIP_UNKNOWN = new MessageKey("geoip.unknown");
    public static final MessageKey GEOIP_DISABLED = new MessageKey("geoip.disabled");
    public static final MessageKey GEOIP_NO_DATABASE = new MessageKey("geoip.no-database");
    public static final MessageKey GEOIP_TARGET = new MessageKey("geoip.target");
    public static final MessageKey GEOIP_UNKNOWN_COUNTRY =
            new MessageKey("geoip.unknown-country");
    public static final MessageKey COMMAND_DESCRIPTION_LOCKDOWN =
            new MessageKey("command.description.lockdown");
    public static final MessageKey COMMAND_DESCRIPTION_STAFFROLLBACK =
            new MessageKey("command.description.staffrollback");
    public static final MessageKey COMMAND_DESCRIPTION_PRUNEHISTORY =
            new MessageKey("command.description.prunehistory");
    public static final MessageKey COMMAND_DESCRIPTION_STATUS =
            new MessageKey("command.description.status");
    public static final MessageKey COMMAND_DESCRIPTION_RELOAD =
            new MessageKey("command.description.reload");
    public static final MessageKey COMMAND_DESCRIPTION_RESET =
            new MessageKey("command.description.reset");
    public static final MessageKey COMMAND_DESCRIPTION_ACCEPT_ALTS =
            new MessageKey("command.description.accept-alts");
    public static final MessageKey ALTS_AUTO_BAN_ACCEPTED =
            new MessageKey("alts.auto-ban.accepted");
    public static final MessageKey ALTS_AUTO_BAN_ALREADY =
            new MessageKey("alts.auto-ban.already");
    public static final MessageKey ALTS_AUTO_BAN_PENDING =
            new MessageKey("alts.auto-ban.pending");
    public static final MessageKey ALTS_AUTO_BAN_CONFIRM =
            new MessageKey("alts.auto-ban.confirm");
    public static final MessageKey COMMAND_DESCRIPTION_ADDLOGIN =
            new MessageKey("command.description.addlogin");
    public static final MessageKey RESET_CONFIRM = new MessageKey("reset.confirm");
    public static final MessageKey RESET_NONE = new MessageKey("reset.none");
    public static final MessageKey RESET_NO_MODE = new MessageKey("reset.no-mode");
    public static final MessageKey RESET_CONSOLE_ONLY = new MessageKey("reset.console-only");
    public static final MessageKey RESET_DONE_DELETE = new MessageKey("reset.done.delete");
    public static final MessageKey RESET_DONE_DEACTIVATE =
            new MessageKey("reset.done.deactivate");
    public static final MessageKey RESET_DONE_PRUNE = new MessageKey("reset.done.prune");
    public static final MessageKey RESET_ACTION_DELETE = new MessageKey("reset.action.delete");
    public static final MessageKey RESET_ACTION_DEACTIVATE =
            new MessageKey("reset.action.deactivate");
    public static final MessageKey RESET_ACTION_PRUNE = new MessageKey("reset.action.prune");
    public static final MessageKey ADDLOGIN_DONE = new MessageKey("addlogin.done");
    public static final MessageKey ADDLOGIN_INVALID_NAME =
            new MessageKey("addlogin.invalid-name");
    public static final MessageKey ADDLOGIN_INVALID_ADDRESS =
            new MessageKey("addlogin.invalid-address");
    public static final MessageKey LOCKDOWN_STARTED = new MessageKey("lockdown.started");
    public static final MessageKey LOCKDOWN_ENDED = new MessageKey("lockdown.ended");
    public static final MessageKey LOCKDOWN_NOT_FOUND = new MessageKey("lockdown.not-found");
    public static final MessageKey LOCKDOWN_STATUS_NONE = new MessageKey("lockdown.status.none");
    public static final MessageKey LOCKDOWN_STATUS_HEADER =
            new MessageKey("lockdown.status.header");
    public static final MessageKey LOCKDOWN_STATUS_ENTRY = new MessageKey("lockdown.status.entry");
    public static final MessageKey ROLLBACK_CONFIRM = new MessageKey("rollback.confirm");
    public static final MessageKey ROLLBACK_DONE = new MessageKey("rollback.done");
    public static final MessageKey ROLLBACK_NONE = new MessageKey("rollback.none");
    public static final MessageKey ROLLBACK_FAILURE_REASON_REQUIRED =
            new MessageKey("rollback.failure.reason-required");
    public static final MessageKey ROLLBACK_FAILURE_FORBIDDEN =
            new MessageKey("rollback.failure.forbidden");
    public static final MessageKey PRUNE_CONFIRM = new MessageKey("prune.confirm");
    public static final MessageKey PRUNE_DONE = new MessageKey("prune.done");
    public static final MessageKey PRUNE_NONE = new MessageKey("prune.none");
    public static final MessageKey STATUS_BODY = new MessageKey("status.body");
    public static final MessageKey RELOAD_DONE = new MessageKey("reload.done");
    public static final MessageKey RELOAD_MESSAGES_PROBLEM =
            new MessageKey("reload.messages-problem");
    public static final MessageKey RELOAD_RESTART = new MessageKey("reload.restart");
    public static final MessageKey RELOAD_ERROR = new MessageKey("reload.error");
    public static final MessageKey RELOAD_FAILED = new MessageKey("reload.failed");
    public static final MessageKey STATUS_INSTANCES = new MessageKey("status.instances");
    public static final MessageKey STATUS_INSTANCE = new MessageKey("status.instance");
    public static final MessageKey RELOAD_OVERRIDES = new MessageKey("reload.overrides");

    public static final MessageKey COMMAND_DESCRIPTION_SETTINGS =
            new MessageKey("command.description.settings");
    public static final MessageKey COMMAND_DESCRIPTION_MESSAGES =
            new MessageKey("command.description.messages");
    public static final MessageKey SETTINGS_LIST_EMPTY = new MessageKey("settings.list.empty");
    public static final MessageKey SETTINGS_LIST_HEADER = new MessageKey("settings.list.header");
    public static final MessageKey SETTINGS_LIST_ENTRY = new MessageKey("settings.list.entry");
    public static final MessageKey SETTINGS_RESET_DONE = new MessageKey("settings.reset.done");
    public static final MessageKey SETTINGS_RESET_ALL_DONE =
            new MessageKey("settings.reset.all-done");
    public static final MessageKey SETTINGS_RESET_CONFIRM =
            new MessageKey("settings.reset.confirm");
    public static final MessageKey SETTINGS_EFFECTIVE_HEADER =
            new MessageKey("settings.effective.header");
    public static final MessageKey SETTINGS_EFFECTIVE_ENVIRONMENT_HEADER =
            new MessageKey("settings.effective.environment.header");
    public static final MessageKey SETTINGS_EFFECTIVE_ENVIRONMENT_ENTRY =
            new MessageKey("settings.effective.environment.entry");
    public static final MessageKey SETTINGS_EFFECTIVE_ENTRY =
            new MessageKey("settings.effective.entry");
    public static final MessageKey SETTINGS_PUBLISH_UNNAMED =
            new MessageKey("settings.publish.unnamed");
    public static final MessageKey SETTINGS_PUBLISH_NONE = new MessageKey("settings.publish.none");
    public static final MessageKey SETTINGS_PUBLISH_HEADER =
            new MessageKey("settings.publish.header");
    public static final MessageKey SETTINGS_PUBLISH_ENTRY =
            new MessageKey("settings.publish.entry");
    public static final MessageKey SETTINGS_PUBLISH_CONFIRM =
            new MessageKey("settings.publish.confirm");
    public static final MessageKey SETTINGS_PUBLISH_DONE = new MessageKey("settings.publish.done");
    public static final MessageKey SETTINGS_SECRET_SET = new MessageKey("settings.secret.set");
    public static final MessageKey SETTINGS_SECRET_EMPTY =
            new MessageKey("settings.secret.empty");
    public static final MessageKey SETTINGS_NOT_OVERRIDDEN =
            new MessageKey("settings.not-overridden");
    public static final MessageKey MESSAGES_LIST_EMPTY = new MessageKey("messages.list.empty");
    public static final MessageKey MESSAGES_LIST_HEADER = new MessageKey("messages.list.header");
    public static final MessageKey MESSAGES_LIST_ENTRY = new MessageKey("messages.list.entry");
    public static final MessageKey MESSAGES_RESET_DONE = new MessageKey("messages.reset.done");
    public static final MessageKey MESSAGES_RESET_ALL_DONE =
            new MessageKey("messages.reset.all-done");
    public static final MessageKey MESSAGES_RESET_CONFIRM =
            new MessageKey("messages.reset.confirm");
    public static final MessageKey MESSAGES_NOT_OVERRIDDEN =
            new MessageKey("messages.not-overridden");
    public static final MessageKey OVERRIDES_INVALID = new MessageKey("overrides.invalid");
    public static final MessageKey OVERRIDES_FORBIDDEN = new MessageKey("overrides.forbidden");
    public static final MessageKey OVERRIDES_CONFLICT = new MessageKey("overrides.conflict");

    public static final MessageKey COMMAND_DESCRIPTION_EDITOR =
            new MessageKey("command.description.editor");
    public static final MessageKey COMMAND_DESCRIPTION_APPLYEDITS =
            new MessageKey("command.description.applyedits");
    public static final MessageKey EDITOR_NOT_SET_UP = new MessageKey("editor.not-set-up");
    public static final MessageKey EDITOR_NO_SECTIONS = new MessageKey("editor.no-sections");
    public static final MessageKey EDITOR_UNKNOWN_SECTION =
            new MessageKey("editor.unknown-section");
    public static final MessageKey EDITOR_OPENING = new MessageKey("editor.opening");
    public static final MessageKey EDITOR_READY = new MessageKey("editor.ready");
    public static final MessageKey EDITOR_FAILED_UNREACHABLE =
            new MessageKey("editor.failed.unreachable");
    public static final MessageKey EDITOR_FAILED_UNAUTHORIZED =
            new MessageKey("editor.failed.unauthorized");
    public static final MessageKey EDITOR_FAILED_TOO_LARGE =
            new MessageKey("editor.failed.too-large");
    public static final MessageKey EDITOR_FAILED_RATE_LIMITED =
            new MessageKey("editor.failed.rate-limited");
    public static final MessageKey EDITOR_FAILED_UNEXPECTED =
            new MessageKey("editor.failed.unexpected");
    public static final MessageKey EDITOR_APPLY_CODE_UNKNOWN =
            new MessageKey("editor.apply.code-unknown");
    public static final MessageKey EDITOR_APPLY_SESSION_UNKNOWN =
            new MessageKey("editor.apply.session-unknown");
    public static final MessageKey EDITOR_APPLY_UNREADABLE =
            new MessageKey("editor.apply.unreadable");
    public static final MessageKey EDITOR_APPLY_OTHER_FORMAT =
            new MessageKey("editor.apply.other-format");
    public static final MessageKey EDITOR_APPLY_INVALID = new MessageKey("editor.apply.invalid");
    public static final MessageKey EDITOR_APPLY_INVALID_ENTRY =
            new MessageKey("editor.apply.invalid-entry");
    public static final MessageKey EDITOR_APPLY_FORBIDDEN =
            new MessageKey("editor.apply.forbidden");
    public static final MessageKey EDITOR_APPLY_SETTING_SET =
            new MessageKey("editor.apply.setting-set");
    public static final MessageKey EDITOR_APPLY_SETTING_RESET =
            new MessageKey("editor.apply.setting-reset");
    public static final MessageKey EDITOR_APPLY_IN_SCOPE =
            new MessageKey("editor.apply.in-scope");
    public static final MessageKey EDITOR_APPLY_SETTING_PUBLISHED =
            new MessageKey("editor.apply.setting-published");
    public static final MessageKey EDITOR_APPLY_SETTING_PUBLISHED_SECRET =
            new MessageKey("editor.apply.setting-published-secret");
    public static final MessageKey EDITOR_APPLY_SETTING_SET_SECRET =
            new MessageKey("editor.apply.setting-set-secret");
    public static final MessageKey EDITOR_APPLY_SETTING_RESET_SECRET =
            new MessageKey("editor.apply.setting-reset-secret");
    public static final MessageKey EDITOR_APPLY_MESSAGE_SET =
            new MessageKey("editor.apply.message-set");
    public static final MessageKey EDITOR_APPLY_MESSAGE_RESET =
            new MessageKey("editor.apply.message-reset");
    public static final MessageKey EDITOR_APPLY_TEMPLATE_CREATED =
            new MessageKey("editor.apply.template-created");
    public static final MessageKey EDITOR_APPLY_TEMPLATE_UPDATED =
            new MessageKey("editor.apply.template-updated");
    public static final MessageKey EDITOR_APPLY_TEMPLATE_FIELD =
            new MessageKey("editor.apply.template-field");
    public static final MessageKey EDITOR_APPLY_TEMPLATE_FIELD_VALUES =
            new MessageKey("editor.apply.template-field-values");
    public static final MessageKey EDITOR_APPLY_TEMPLATE_DELETED =
            new MessageKey("editor.apply.template-deleted");
    public static final MessageKey EDITOR_APPLY_CONFLICT = new MessageKey("editor.apply.conflict");
    public static final MessageKey EDITOR_APPLY_FAILED = new MessageKey("editor.apply.failed");
    public static final MessageKey EDITOR_APPLY_FAILED_FORBIDDEN =
            new MessageKey("editor.apply.failed-forbidden");
    public static final MessageKey EDITOR_APPLY_SUMMARY = new MessageKey("editor.apply.summary");
    public static final MessageKey EDITOR_APPLY_UNCHANGED =
            new MessageKey("editor.apply.unchanged");
    public static final MessageKey EDITOR_APPLY_REPLAYED =
            new MessageKey("editor.apply.replayed");
    public static final MessageKey EDITOR_APPLIED_BY = new MessageKey("editor.applied-by");
    public static final MessageKey EDITOR_APPLIED_LIVE = new MessageKey("editor.applied-live");
    public static final MessageKey EDITOR_LIVE = new MessageKey("editor.live");
    public static final MessageKey EDITOR_APPLY_CONFLICT_HINT =
            new MessageKey("editor.apply.conflict-hint");

    public static final MessageKey COMMAND_DESCRIPTION_AUDIT =
            new MessageKey("command.description.audit");
    public static final MessageKey AUDIT_HEADER = new MessageKey("audit.header");
    public static final MessageKey AUDIT_ENTRY = new MessageKey("audit.entry");
    public static final MessageKey AUDIT_SUBJECT_PUNISHMENT =
            new MessageKey("audit.subject.punishment");
    public static final MessageKey AUDIT_SUBJECT_TEMPLATE =
            new MessageKey("audit.subject.template");
    public static final MessageKey AUDIT_SUBJECT_SETTINGS =
            new MessageKey("audit.subject.settings");
    public static final MessageKey AUDIT_SUBJECT_MESSAGE =
            new MessageKey("audit.subject.message");
    public static final MessageKey AUDIT_SUBJECT_PLAYER = new MessageKey("audit.subject.player");
    public static final MessageKey AUDIT_SUBJECT_ALLOW_LIST =
            new MessageKey("audit.subject.allow-list");
    public static final MessageKey AUDIT_SUBJECT_IMPORT = new MessageKey("audit.subject.import");
    public static final MessageKey AUDIT_SUBJECT_ADDRESS =
            new MessageKey("audit.subject.address");
    public static final MessageKey AUDIT_EXPORTED = new MessageKey("audit.exported");
    public static final MessageKey AUDIT_UNKNOWN_ACTION = new MessageKey("audit.unknown-action");
    public static final MessageKey AUDIT_INVALID_PAGE = new MessageKey("audit.invalid-page");

    public static final MessageKey COMMAND_DESCRIPTION_IMPORT =
            new MessageKey("command.description.import");
    public static final MessageKey IMPORT_UNKNOWN_SOURCE = new MessageKey("import.unknown-source");
    public static final MessageKey IMPORT_CONFIRM = new MessageKey("import.confirm");
    public static final MessageKey IMPORT_STARTED = new MessageKey("import.started");
    public static final MessageKey IMPORT_STARTED_DRY_RUN =
            new MessageKey("import.started-dry-run");
    public static final MessageKey IMPORT_BUSY = new MessageKey("import.busy");
    public static final MessageKey IMPORT_NOT_CONFIGURED = new MessageKey("import.not-configured");
    public static final MessageKey IMPORT_CONFIG_INVALID = new MessageKey("import.config-invalid");
    public static final MessageKey IMPORT_UNREACHABLE = new MessageKey("import.unreachable");
    public static final MessageKey IMPORT_UNREADABLE = new MessageKey("import.unreadable");
    public static final MessageKey IMPORT_NOT_SAKURABANS = new MessageKey("import.not-sakurabans");
    public static final MessageKey IMPORT_OTHER_VERSION = new MessageKey("import.other-version");
    public static final MessageKey IMPORT_TARGET_NOT_EMPTY =
            new MessageKey("import.target-not-empty");
    public static final MessageKey IMPORT_FAILED = new MessageKey("import.failed");
    public static final MessageKey IMPORT_REPORT = new MessageKey("import.report.done");
    public static final MessageKey IMPORT_REPORT_DRY_RUN = new MessageKey("import.report.dry-run");
    public static final MessageKey IMPORT_REPORT_TABLES = new MessageKey("import.report.tables");
    public static final MessageKey IMPORT_REPORT_FAILURE = new MessageKey("import.report.failure");

    // Optional texts of a temporary punishment and of one on an address: the most specific
    // one a server defines is used, an address before a length.
    public static final MessageKey NOTIFY_BAN_TEMPORARY =
            optional("notify.ban-temporary", NOTIFY_BAN);
    public static final MessageKey NOTIFY_BAN_IP = optional("notify.ban-ip", NOTIFY_BAN);
    public static final MessageKey NOTIFY_BAN_IP_TEMPORARY = optional("notify.ban-ip-temporary",
            optional("notify.ban-ip", NOTIFY_BAN_TEMPORARY));
    public static final MessageKey NOTIFY_MUTE_TEMPORARY =
            optional("notify.mute-temporary", NOTIFY_MUTE);
    public static final MessageKey NOTIFY_MUTE_IP = optional("notify.mute-ip", NOTIFY_MUTE);
    public static final MessageKey NOTIFY_MUTE_IP_TEMPORARY = optional("notify.mute-ip-temporary",
            optional("notify.mute-ip", NOTIFY_MUTE_TEMPORARY));
    public static final MessageKey BROADCAST_BAN_TEMPORARY =
            optional("broadcast.ban-temporary", BROADCAST_BAN);
    public static final MessageKey BROADCAST_BAN_IP = optional("broadcast.ban-ip", BROADCAST_BAN);
    public static final MessageKey BROADCAST_BAN_IP_TEMPORARY = optional("broadcast.ban-ip-temporary",
            optional("broadcast.ban-ip", BROADCAST_BAN_TEMPORARY));
    public static final MessageKey BROADCAST_MUTE_TEMPORARY =
            optional("broadcast.mute-temporary", BROADCAST_MUTE);
    public static final MessageKey BROADCAST_MUTE_IP = optional("broadcast.mute-ip", BROADCAST_MUTE);
    public static final MessageKey BROADCAST_MUTE_IP_TEMPORARY = optional("broadcast.mute-ip-temporary",
            optional("broadcast.mute-ip", BROADCAST_MUTE_TEMPORARY));

    private static final List<MessageKey> ALL = Arrays.stream(MessageKey.class.getDeclaredFields())
            .filter(field -> Modifier.isStatic(field.getModifiers())
                    && field.getType() == MessageKey.class)
            .map(MessageKey::read)
            .toList();

    public MessageKey(final String key) {
        this(key, null);
    }

    public static MessageKey optional(final String key, final MessageKey fallback) {
        return new MessageKey(key, Preconditions.checkNotNull(fallback, "fallback"));
    }

    public boolean optional() {
        return this.fallback != null;
    }

    public static List<MessageKey> all() {
        return ALL;
    }

    /** The shipped key this one reads as in the end: itself unless it is optional. */
    public MessageKey shipped() {
        MessageKey current = this;
        while (current.fallback != null) {
            current = current.fallback;
        }
        return current;
    }

    /** The keys tried after this one, in order; empty unless it is optional. */
    public List<String> fallbacks() {
        final List<String> keys = new ArrayList<>();
        for (MessageKey current = this.fallback; current != null; current = current.fallback) {
            keys.add(current.key());
        }
        return List.copyOf(keys);
    }

    private static MessageKey read(final Field field) {
        try {
            return (MessageKey) field.get(null);
        } catch (final IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }
}
