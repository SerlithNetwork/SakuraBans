package net.serlith.sakurabans.core.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.serlith.sakurabans.api.model.AddressVictim;
import net.serlith.sakurabans.api.model.ErasedAddressVictim;
import net.serlith.sakurabans.api.model.KnownAddress;
import net.serlith.sakurabans.api.model.Victim;
import net.serlith.sakurabans.core.message.Formats;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.message.Placeholders;
import net.serlith.sakurabans.core.model.AuditAddresses;
import net.serlith.sakurabans.core.model.AuditEntry;
import net.serlith.sakurabans.core.model.SubjectType;
import net.serlith.sakurabans.core.player.NameCache;
import net.serlith.sakurabans.core.storage.DisplayIdCodec;
import net.serlith.sakurabans.core.util.AddressMasks;
import net.serlith.sakurabans.core.util.Uuids;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

public final class AuditLines {

    private static final int SHORT_HASH = 8;
    private static final int SUMMARY = 80;

    private final CommandRegistrar registrar;
    private final CommandRunner runner;
    private final Replies replies;
    private final Placeholders placeholders;
    private final Formats formats;
    private final DisplayIdCodec displayIds;
    private final NameCache names;

    public AuditLines(final CommandRegistrar registrar, final CommandRunner runner,
            final Replies replies, final Placeholders placeholders, final Formats formats,
            final DisplayIdCodec displayIds, final NameCache names) {
        this.registrar = registrar;
        this.runner = runner;
        this.replies = replies;
        this.placeholders = placeholders;
        this.formats = formats;
        this.displayIds = displayIds;
        this.names = names;
    }

    /**
     * The placeholders of an entry; {@code addresses} resolves its address tokens and address
     * subject ({@link net.serlith.sakurabans.core.storage.repository.AuditRepository#addresses}).
     */
    public TagResolver values(final CommandActor actor, final AuditEntry entry,
            final AuditAddresses addresses) {
        final Locale locale = this.runner.locale(actor);
        final boolean show = this.replies.showAddresses(actor);
        final String old = this.summary(entry.oldValue(), show, locale, addresses);
        final String updated = this.summary(entry.newValue(), show, locale, addresses);
        return TagResolver.resolver(
                Placeholder.unparsed("at", this.formats.instant(entry.at(), locale)),
                Placeholder.unparsed("action", entry.action().name().toLowerCase(Locale.ROOT)),
                Placeholder.unparsed("actor",
                        this.placeholders.operator(entry.actor().operator(), locale)),
                Placeholder.unparsed("source",
                        this.placeholders.source(entry.actor().source(), locale)),
                Placeholder.unparsed("old", old.isEmpty() ? "" : old + " → "),
                Placeholder.unparsed("new", updated),
                Placeholder.component("subject",
                        this.subject(actor, entry, show, locale, addresses)));
    }

    /** The subject as an export or a log writes it: the same masking, as plain text. */
    public String subjectText(final AuditEntry entry, final boolean show, final Locale locale,
            final AuditAddresses addresses) {
        return switch (entry.subjectType()) {
            case ADDRESS_HASH -> this.addressSubject(entry, show, locale, addresses);
            case PLAYER, ALLOW_LIST -> this.player(entry.subjectId(), show);
            case PUNISHMENT -> this.punishmentLabel(entry.subjectId());
            default -> show ? entry.subjectId() : AddressMasks.censor(entry.subjectId());
        };
    }

    /** The subject as an export holds it: the raw id masked, or an address subject resolved. */
    public String exportSubject(final AuditEntry entry, final boolean show, final Locale locale,
            final AuditAddresses addresses) {
        return entry.subjectType() == SubjectType.ADDRESS_HASH
                ? this.addressSubject(entry, show, locale, addresses)
                : this.text(entry.subjectId(), show, locale, addresses);
    }

    /** A value masked by the viewer's rule, with each address token resolved. */
    public String text(final String value, final boolean show, final Locale locale,
            final AuditAddresses addresses) {
        // Tokens are hex, which the mask never touches; a resolved address is masked by itself.
        final String masked = show ? value : AddressMasks.censor(value);
        return addresses.resolve(masked, address -> this.address(address, show, locale));
    }

    private String address(final KnownAddress address, final boolean show,
            final Locale locale) {
        final Victim victim = address.address().<Victim>map(AddressVictim::of)
                .orElseGet(() -> ErasedAddressVictim.of(address.hash(), null));
        return this.placeholders.victim(victim, locale, this.names::name, show);
    }

    /** The address when it has plain text, else the hash's short label. */
    private String addressSubject(final AuditEntry entry, final boolean show,
            final Locale locale, final AuditAddresses addresses) {
        if (!AuditAddresses.addressSubject(entry)) {
            return shortHash(entry.subjectId());
        }
        final KnownAddress address = addresses.address(entry.subjectId());
        return address.address().isPresent()
                ? this.address(address, show, locale) : shortHash(entry.subjectId());
    }

    private String summary(final @Nullable String value, final boolean show,
            final Locale locale, final AuditAddresses addresses) {
        if (value == null) {
            return "";
        }
        final String shown = this.text(value, show, locale, addresses);
        return shown.length() <= SUMMARY ? shown : shown.substring(0, SUMMARY) + "…";
    }

    private Component subject(final CommandActor actor, final AuditEntry entry,
            final boolean show, final Locale locale, final AuditAddresses addresses) {
        final MessageKey key = switch (entry.subjectType()) {
            case PUNISHMENT -> MessageKey.AUDIT_SUBJECT_PUNISHMENT;
            case TEMPLATE -> MessageKey.AUDIT_SUBJECT_TEMPLATE;
            case SETTINGS -> MessageKey.AUDIT_SUBJECT_SETTINGS;
            case MESSAGE -> MessageKey.AUDIT_SUBJECT_MESSAGE;
            case PLAYER -> MessageKey.AUDIT_SUBJECT_PLAYER;
            case ALLOW_LIST -> MessageKey.AUDIT_SUBJECT_ALLOW_LIST;
            case IMPORT -> MessageKey.AUDIT_SUBJECT_IMPORT;
            case ADDRESS_HASH -> MessageKey.AUDIT_SUBJECT_ADDRESS_HASH;
            case VICTIM -> MessageKey.AUDIT_SUBJECT_VICTIM;
        };
        final Component rendered = this.runner.render(actor, key, Placeholder.unparsed("id",
                this.subjectText(entry, show, locale, addresses)));
        if (entry.subjectType() != SubjectType.PUNISHMENT || this.id(entry.subjectId()) < 1) {
            return rendered;
        }
        final String root = this.registrar.label(SakuraCommands.ROOT).orElse(SakuraCommands.ROOT);
        return rendered.clickEvent(ClickEvent.runCommand("/" + root + " info "
                + this.displayIds.display(this.id(entry.subjectId()))));
    }

    private String punishmentLabel(final String subjectId) {
        final long id = this.id(subjectId);
        return id < 1 ? subjectId : this.displayIds.display(id);
    }

    private long id(final String subjectId) {
        try {
            return Long.parseLong(subjectId);
        } catch (final NumberFormatException e) {
            return -1;
        }
    }

    private String player(final String subjectId, final boolean show) {
        final Optional<UUID> uuid = Uuids.parse(subjectId);
        if (uuid.isPresent()) {
            return this.names.name(uuid.get()).orElse(subjectId);
        }
        return show ? subjectId : AddressMasks.censor(subjectId);
    }

    private static String shortHash(final String hash) {
        return hash.length() <= SHORT_HASH ? hash : hash.substring(0, SHORT_HASH);
    }
}
