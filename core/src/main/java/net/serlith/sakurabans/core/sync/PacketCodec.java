package net.serlith.sakurabans.core.sync;

import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.serlith.sakurabans.api.model.Visibility;
import net.serlith.sakurabans.core.model.SubjectType;
import org.jspecify.annotations.Nullable;

import java.io.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class PacketCodec {

    static final int VERSION = 1;
    private static final int ENFORCE = 0;
    private static final int REVOKE = 1;
    private static final int EDITED = 2;
    private static final int ENDED = 3;
    private static final int EXPUNGED = 4;
    private static final int ERASED = 5;
    private static final int ALLOW_LIST = 6;
    private static final int LOCKDOWN = 7;
    private static final int ENTITY_CHANGED = 8;
    private static final int IMPORTED = 9;
    private static final int KICKED = 10;
    private static final int RESET = 11;
    private static final int ALTS_AUTO_BANNED = 12;
    // D45 staff notices. An older build logs "unknown type" and skips them.
    private static final int JOIN_ATTEMPT = 13;
    private static final int CHAT_ATTEMPT = 14;
    private static final int GEOIP_ATTEMPT = 15;
    private static final int ALTS_JOIN = 16;
    private static final int MAX_NAMES = 10_000;
    /** The size of {@code sb_sync_messages.payload}. */
    static final int MAX_PAYLOAD = 16_384;

    private final UUID instanceId;
    private final ComponentLogger logger;

    public PacketCodec(final UUID instanceId, final ComponentLogger logger) {
        this.instanceId = instanceId;
        this.logger = logger;
    }

    public byte[] encode(final SyncPacket packet) {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeByte(VERSION);
            out.writeLong(this.instanceId.getMostSignificantBits());
            out.writeLong(this.instanceId.getLeastSignificantBits());
            switch (packet) {
                case SyncPacket.PunishmentEnforcePacket enforce -> {
                    out.writeByte(ENFORCE);
                    out.writeLong(enforce.punishmentId());
                    out.writeBoolean(enforce.supersededIdOrNull() != null);
                    if (enforce.supersededIdOrNull() != null) {
                        out.writeLong(enforce.supersededIdOrNull());
                    }
                    out.writeUTF(enforce.visibility().name());
                }
                case SyncPacket.PunishmentRevokePacket revoke -> {
                    out.writeByte(REVOKE);
                    out.writeLong(revoke.punishmentId());
                    out.writeUTF(revoke.visibility().name());
                }
                case SyncPacket.PunishmentEditedPacket edited -> {
                    out.writeByte(EDITED);
                    out.writeLong(edited.punishmentId());
                    out.writeBoolean(edited.rescoped());
                }
                case SyncPacket.PunishmentsEndedPacket ended -> {
                    out.writeByte(ENDED);
                    out.writeInt(ended.punishmentIds().size());
                    for (final long id : ended.punishmentIds()) {
                        out.writeLong(id);
                    }
                }
                case SyncPacket.PunishmentExpungedPacket expunged -> {
                    out.writeByte(EXPUNGED);
                    out.writeLong(expunged.punishmentId());
                    out.writeBoolean(expunged.range());
                }
                case SyncPacket.PlayerDataErasedPacket erased -> {
                    out.writeByte(ERASED);
                    out.writeLong(erased.uuid().getMostSignificantBits());
                    out.writeLong(erased.uuid().getLeastSignificantBits());
                }
                case SyncPacket.AllowListChangedPacket allowList -> out.writeByte(ALLOW_LIST);
                case SyncPacket.LockdownChangedPacket lockdown -> out.writeByte(LOCKDOWN);
                case SyncPacket.EntityChangedPacket changed -> {
                    out.writeByte(ENTITY_CHANGED);
                    out.writeUTF(changed.entity().name());
                }
                case SyncPacket.ImportedPacket imported -> out.writeByte(IMPORTED);
                case SyncPacket.PlayerKickedPacket kicked -> {
                    out.writeByte(KICKED);
                    out.writeLong(kicked.uuid().getMostSignificantBits());
                    out.writeLong(kicked.uuid().getLeastSignificantBits());
                    out.writeUTF(kicked.reason());
                }
                case SyncPacket.PunishmentsResetPacket reset -> out.writeByte(RESET);
                case SyncPacket.AltsAutoBannedPacket banned -> {
                    out.writeByte(ALTS_AUTO_BANNED);
                    out.writeLong(banned.banId());
                    out.writeInt(banned.names().size());
                    for (final String name : banned.names()) {
                        out.writeUTF(name);
                    }
                }
                case SyncPacket.JoinAttemptPacket join -> {
                    out.writeByte(JOIN_ATTEMPT);
                    out.writeLong(join.banId());
                    writePlayer(out, join);
                    writeOptional(out, join.countryOrNull());
                }
                case SyncPacket.ChatAttemptPacket chat -> {
                    out.writeByte(CHAT_ATTEMPT);
                    out.writeLong(chat.muteId());
                    writePlayer(out, chat);
                    out.writeUTF(chat.message());
                }
                case SyncPacket.GeoIpAttemptPacket geoip -> {
                    out.writeByte(GEOIP_ATTEMPT);
                    writePlayer(out, geoip);
                    writeOptional(out, geoip.countryOrNull());
                }
                case SyncPacket.AltsJoinPacket alts -> {
                    out.writeByte(ALTS_JOIN);
                    writePlayer(out, alts);
                    writeAlts(out, alts.all());
                    out.writeBoolean(alts.visibleOrNull() != null);
                    if (alts.visibleOrNull() != null) {
                        writeAlts(out, alts.visibleOrNull());
                    }
                    writeOptional(out, alts.countryOrNull());
                }
            }
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
        final byte[] encoded = bytes.toByteArray();
        if (encoded.length > MAX_PAYLOAD) {
            throw new IllegalArgumentException("A sync message of " + encoded.length
                    + " bytes doesn't fit the payload column: " + packet);
        }
        return encoded;
    }

    private static void writePlayer(final DataOutputStream out,
            final SyncPacket.StaffNoticePacket notice) throws IOException {
        out.writeLong(notice.uuid().getMostSignificantBits());
        out.writeLong(notice.uuid().getLeastSignificantBits());
        out.writeUTF(notice.name());
    }

    private static void writeOptional(final DataOutputStream out, final @Nullable String text)
            throws IOException {
        out.writeBoolean(text != null);
        if (text != null) {
            out.writeUTF(text);
        }
    }

    private static void writeAlts(final DataOutputStream out,
            final SyncPacket.AltsJoinPacket.Alts alts) throws IOException {
        out.writeInt(alts.count());
        out.writeInt(alts.shown().size());
        for (final SyncPacket.AltsJoinPacket.Alt alt : alts.shown()) {
            out.writeUTF(alt.name());
            out.writeBoolean(alt.punished());
        }
    }

    private static @Nullable String readOptional(final DataInputStream in) throws IOException {
        return in.readBoolean() ? in.readUTF() : null;
    }

    private static SyncPacket.AltsJoinPacket.Alts readAlts(final DataInputStream in)
            throws IOException {
        final int count = in.readInt();
        final int shown = in.readInt();
        if (shown < 0 || shown > SyncPacket.StaffNoticePacket.MAX_ALTS) {
            throw new IllegalArgumentException("too many alts");
        }
        final List<SyncPacket.AltsJoinPacket.Alt> alts = new ArrayList<>(shown);
        for (int i = 0; i < shown; i++) {
            alts.add(new SyncPacket.AltsJoinPacket.Alt(in.readUTF(), in.readBoolean()));
        }
        return new SyncPacket.AltsJoinPacket.Alts(count, alts);
    }

    public Optional<SyncPacket> decode(final byte[] data) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            final int version = in.readUnsignedByte();
            if (version != VERSION) {
                this.logger.warn("Ignoring a sync message of version {} (this instance reads {});"
                        + " do all instances run the same SakuraBans version?", version, VERSION);
                return Optional.empty();
            }
            if (new UUID(in.readLong(), in.readLong()).equals(this.instanceId)) {
                return Optional.empty();
            }
            return switch (in.readUnsignedByte()) {
                case ENFORCE -> {
                    final long id = in.readLong();
                    final Long superseded = in.readBoolean() ? in.readLong() : null;
                    yield Optional.of(new SyncPacket.PunishmentEnforcePacket(id, superseded,
                            Visibility.valueOf(in.readUTF())));
                }
                case REVOKE -> Optional.of(new SyncPacket.PunishmentRevokePacket(in.readLong(),
                        Visibility.valueOf(in.readUTF())));
                case EDITED -> Optional.of(new SyncPacket.PunishmentEditedPacket(in.readLong(),
                        in.readBoolean()));
                case ENDED -> {
                    final int count = in.readInt();
                    final List<Long> ids = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        ids.add(in.readLong());
                    }
                    yield Optional.of(new SyncPacket.PunishmentsEndedPacket(ids));
                }
                case EXPUNGED -> Optional.of(new SyncPacket.PunishmentExpungedPacket(
                        in.readLong(), in.readBoolean()));
                case ERASED -> Optional.of(new SyncPacket.PlayerDataErasedPacket(
                        new UUID(in.readLong(), in.readLong())));
                case ALLOW_LIST -> Optional.of(new SyncPacket.AllowListChangedPacket());
                case LOCKDOWN -> Optional.of(new SyncPacket.LockdownChangedPacket());
                case ENTITY_CHANGED -> Optional.of(new SyncPacket.EntityChangedPacket(
                        SubjectType.valueOf(in.readUTF())));
                case IMPORTED -> Optional.of(new SyncPacket.ImportedPacket());
                case KICKED -> Optional.of(new SyncPacket.PlayerKickedPacket(
                        new UUID(in.readLong(), in.readLong()), in.readUTF()));
                case RESET -> Optional.of(new SyncPacket.PunishmentsResetPacket());
                case ALTS_AUTO_BANNED -> {
                    final long banId = in.readLong();
                    final int count = in.readInt();
                    if (count < 0 || count > MAX_NAMES) {
                        throw new IllegalArgumentException("too many names");
                    }
                    final List<String> names = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        names.add(in.readUTF());
                    }
                    yield Optional.of(new SyncPacket.AltsAutoBannedPacket(banId, names));
                }
                case JOIN_ATTEMPT -> {
                    final long banId = in.readLong();
                    final UUID uuid = new UUID(in.readLong(), in.readLong());
                    final String name = in.readUTF();
                    yield Optional.of(new SyncPacket.JoinAttemptPacket(banId, uuid, name,
                            readOptional(in)));
                }
                case CHAT_ATTEMPT -> {
                    final long muteId = in.readLong();
                    final UUID uuid = new UUID(in.readLong(), in.readLong());
                    final String name = in.readUTF();
                    yield Optional.of(new SyncPacket.ChatAttemptPacket(muteId, uuid, name,
                            in.readUTF()));
                }
                case GEOIP_ATTEMPT -> {
                    final UUID uuid = new UUID(in.readLong(), in.readLong());
                    final String name = in.readUTF();
                    yield Optional.of(new SyncPacket.GeoIpAttemptPacket(uuid, name,
                            readOptional(in)));
                }
                case ALTS_JOIN -> {
                    final UUID uuid = new UUID(in.readLong(), in.readLong());
                    final String name = in.readUTF();
                    final SyncPacket.AltsJoinPacket.Alts all = readAlts(in);
                    final SyncPacket.AltsJoinPacket.Alts visible =
                            in.readBoolean() ? readAlts(in) : null;
                    yield Optional.of(new SyncPacket.AltsJoinPacket(uuid, name, all, visible,
                            readOptional(in)));
                }
                default -> {
                    this.logger.warn("Ignoring a sync message of an unknown type");
                    yield Optional.empty();
                }
            };
        } catch (final IOException | IllegalArgumentException e) {
            this.logger.warn("Ignoring a sync message that can't be read", e);
            return Optional.empty();
        }
    }

}
