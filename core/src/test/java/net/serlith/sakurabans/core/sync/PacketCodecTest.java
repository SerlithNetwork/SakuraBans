package net.serlith.sakurabans.core.sync;

import net.serlith.sakurabans.api.model.Visibility;
import net.serlith.sakurabans.core.RecordingLogger;
import net.serlith.sakurabans.core.model.SubjectType;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

class PacketCodecTest {

    private static final UUID PLAYER = UUID.fromString("0f6b8d6a-1d34-4b2e-9c1e-5b7a1e1d2c3b");

    private static final List<SyncPacket> PACKETS = List.of(
            SyncPacket.PunishmentEnforcePacket.of(7),
            new SyncPacket.PunishmentEnforcePacket(8, 3L, Visibility.NORMAL),
            new SyncPacket.PunishmentEnforcePacket(8, null, Visibility.SILENT),
            new SyncPacket.PunishmentEnforcePacket(8, 3L, Visibility.HIDDEN),
            new SyncPacket.PunishmentEnforcePacket(8, null, Visibility.QUIET),
            new SyncPacket.PunishmentRevokePacket(9, Visibility.SILENT),
            new SyncPacket.PunishmentRevokePacket(9, Visibility.HIDDEN),
            new SyncPacket.PunishmentEditedPacket(4, true),
            new SyncPacket.PunishmentEditedPacket(4, false),
            new SyncPacket.PunishmentsEndedPacket(List.of(5L)),
            new SyncPacket.PunishmentsEndedPacket(List.of(1L, 2L, Long.MAX_VALUE)),
            new SyncPacket.PunishmentExpungedPacket(12, true),
            new SyncPacket.PunishmentExpungedPacket(13, false),
            new SyncPacket.PlayerDataErasedPacket(UUID.randomUUID()),
            new SyncPacket.AllowListChangedPacket(),
            new SyncPacket.LockdownChangedPacket(),
            new SyncPacket.EntityChangedPacket(SubjectType.TEMPLATE),
            new SyncPacket.EntityChangedPacket(SubjectType.SETTINGS),
            new SyncPacket.EntityChangedPacket(SubjectType.MESSAGE),
            new SyncPacket.ImportedPacket(),
            new SyncPacket.PlayerKickedPacket(PLAYER, "Restarting"),
            new SyncPacket.PunishmentsResetPacket(),
            new SyncPacket.AltsAutoBannedPacket(7L, List.of("Alex", "Bob")));

    private static final List<SyncPacket> NOTICES = List.of(
            new SyncPacket.JoinAttemptPacket(7, PLAYER, "Steve", "United Kingdom"),
            new SyncPacket.JoinAttemptPacket(7, PLAYER, "Steve", null),
            new SyncPacket.JoinAttemptPacket(Long.MAX_VALUE, PLAYER, "", ""),
            new SyncPacket.GeoIpAttemptPacket(PLAYER, "Steve", "Côte d'Ivoire"),
            new SyncPacket.GeoIpAttemptPacket(PLAYER, "Steve", null),
            new SyncPacket.ChatAttemptPacket(3, PLAYER, "Steve", "hello"),
            new SyncPacket.ChatAttemptPacket(3, PLAYER, "Steve", ""),
            new SyncPacket.ChatAttemptPacket(3, PLAYER, ".Bédrock_Ünïcode", "日本語 🌸 ß"),
            new SyncPacket.AltsJoinPacket(PLAYER, "Steve", alts(0, 0), null, null),
            new SyncPacket.AltsJoinPacket(PLAYER, "Steve", alts(5, 3), alts(2, 2), "Japan"),
            new SyncPacket.AltsJoinPacket(PLAYER, "Steve", alts(3, 3), alts(0, 0), null));

    private final RecordingLogger log = new RecordingLogger();
    private final PacketCodec sender = new PacketCodec(UUID.randomUUID(), this.log.logger());
    private final PacketCodec receiver = new PacketCodec(UUID.randomUUID(), this.log.logger());

    private static SyncPacket.AltsJoinPacket.Alts alts(final int count, final int shown) {
        final List<SyncPacket.AltsJoinPacket.Alt> names = new ArrayList<>();
        for (int i = 0; i < shown; i++) {
            names.add(new SyncPacket.AltsJoinPacket.Alt("Alt_" + i + "_é", i % 2 == 0));
        }
        return new SyncPacket.AltsJoinPacket.Alts(count, names);
    }

    private static Stream<Class<?>> leaves(final Class<?> type) {
        return type.isSealed()
                ? Stream.of(type.getPermittedSubclasses()).flatMap(PacketCodecTest::leaves)
                : Stream.of(type);
    }

    @Test
    void everyPacketRoundTrips() {
        final List<SyncPacket> all = Stream.concat(PACKETS.stream(), NOTICES.stream()).toList();
        for (final SyncPacket packet : all) {
            Assertions.assertThat(this.receiver.decode(this.sender.encode(packet)))
                    .contains(packet);
        }
        Assertions.assertThat(all).extracting(Object::getClass).map(Class.class::cast)
                .containsAll(leaves(SyncPacket.class).toList());
        Assertions.assertThat(this.log.entries("warn")).isEmpty();
    }

    @Test
    void packetsStaySmall() {
        for (final SyncPacket packet : PACKETS) {
            Assertions.assertThat(this.sender.encode(packet).length).as("%s", packet)
                    .isLessThanOrEqualTo(64);
        }
    }

    @Test
    void staffNoticesAreCutToFitThePayloadColumn() {
        // Three bytes per character in modified UTF-8, the most a char takes.
        final String longest = "語".repeat(10_000);
        final List<SyncPacket.AltsJoinPacket.Alt> many = Collections.nCopies(500,
                new SyncPacket.AltsJoinPacket.Alt(longest, true));
        final List<SyncPacket> maximal = List.of(
                new SyncPacket.JoinAttemptPacket(1, PLAYER, longest, longest),
                new SyncPacket.GeoIpAttemptPacket(PLAYER, longest, longest),
                new SyncPacket.ChatAttemptPacket(1, PLAYER, longest, longest),
                new SyncPacket.AltsJoinPacket(PLAYER, longest,
                        new SyncPacket.AltsJoinPacket.Alts(Integer.MAX_VALUE, many),
                        new SyncPacket.AltsJoinPacket.Alts(500, many), longest));
        for (final SyncPacket packet : maximal) {
            final byte[] encoded = this.sender.encode(packet);
            Assertions.assertThat(encoded.length).isLessThanOrEqualTo(PacketCodec.MAX_PAYLOAD);
            Assertions.assertThat(this.receiver.decode(encoded)).contains(packet);
        }
        final SyncPacket.ChatAttemptPacket chat =
                (SyncPacket.ChatAttemptPacket) maximal.get(2);
        Assertions.assertThat(chat.message()).hasSize(SyncPacket.StaffNoticePacket.MAX_MESSAGE);
        Assertions.assertThat(chat.name()).hasSize(SyncPacket.StaffNoticePacket.MAX_NAME);
        final SyncPacket.AltsJoinPacket alts = (SyncPacket.AltsJoinPacket) maximal.get(3);
        Assertions.assertThat(alts.all().shown()).hasSize(SyncPacket.StaffNoticePacket.MAX_ALTS);
        Assertions.assertThat(alts.all().count()).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    void cutsNeverSplitSurrogatePairs() {
        final String flowers = "a" + "🌸".repeat(200);
        final SyncPacket.ChatAttemptPacket chat =
                new SyncPacket.ChatAttemptPacket(1, PLAYER, "Steve", flowers);

        Assertions.assertThat(chat.message()).hasSize(SyncPacket.StaffNoticePacket.MAX_MESSAGE - 1)
                .endsWith("🌸");
        Assertions.assertThat(this.receiver.decode(this.sender.encode(chat))).contains(chat);
    }

    @Test
    void ownPacketsAreSkipped() {
        Assertions.assertThat(this.sender.decode(
                this.sender.encode(SyncPacket.PunishmentEnforcePacket.of(1)))).isEmpty();
        Assertions.assertThat(this.sender.decode(this.sender.encode(NOTICES.getFirst())))
                .isEmpty();
    }

    @Test
    void otherVersionsAndGarbageAreIgnoredWithWarnings() {
        final byte[] packet = this.sender.encode(SyncPacket.PunishmentEnforcePacket.of(1));
        packet[0] = 9;

        Assertions.assertThat(this.receiver.decode(packet)).isEmpty();
        Assertions.assertThat(this.receiver.decode(new byte[] {1, 2})).isEmpty();
        Assertions.assertThat(this.log.entries("warn")).hasSize(2);
    }

    @Test
    void unknownTypesAreSkippedAsAnOlderBuildSkipsTheStaffNotices() {
        final byte[] packet = this.sender.encode(NOTICES.getFirst());
        // Version, sender, then the type.
        packet[17] = (byte) 200;

        Assertions.assertThat(this.receiver.decode(packet)).isEmpty();
        Assertions.assertThat(this.log.entries("warn")).extracting(RecordingLogger.Entry::format)
                .singleElement().asString().contains("unknown type");
    }
}
