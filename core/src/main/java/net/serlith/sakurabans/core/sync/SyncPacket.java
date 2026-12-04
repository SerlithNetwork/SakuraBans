package net.serlith.sakurabans.core.sync;

import com.google.common.base.Preconditions;
import net.serlith.sakurabans.api.model.Lengths;
import net.serlith.sakurabans.api.model.Visibility;
import net.serlith.sakurabans.core.model.SubjectType;
import net.serlith.sakurabans.core.util.Strings;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public sealed interface SyncPacket {

    /** {@code visibility}: how the command that made it is announced; it isn't stored. */
    record PunishmentEnforcePacket(long punishmentId, @Nullable Long supersededIdOrNull,
            Visibility visibility) implements SyncPacket {

        public PunishmentEnforcePacket {
            Preconditions.checkNotNull(visibility, "visibility");
        }

        public static PunishmentEnforcePacket of(final long punishmentId) {
            return new PunishmentEnforcePacket(punishmentId, null, Visibility.NORMAL);
        }

        public Optional<Long> supersededId() {
            return Optional.ofNullable(this.supersededIdOrNull);
        }
    }

    record PunishmentRevokePacket(long punishmentId, Visibility visibility)
            implements SyncPacket {
    }

    record PlayerKickedPacket(UUID uuid, String reason) implements SyncPacket {
    }

    record PunishmentsResetPacket() implements SyncPacket {
    }

    record PunishmentEditedPacket(long punishmentId, boolean rescoped) implements SyncPacket {
    }

    record PunishmentsEndedPacket(List<Long> punishmentIds) implements SyncPacket {

        public PunishmentsEndedPacket {
            punishmentIds = List.copyOf(punishmentIds);
        }
    }

    record PunishmentExpungedPacket(long punishmentId, boolean range) implements SyncPacket {
    }

    record PlayerDataErasedPacket(UUID uuid) implements SyncPacket {
    }

    record AllowListChangedPacket() implements SyncPacket {
    }

    record LockdownChangedPacket() implements SyncPacket {
    }

    record EntityChangedPacket(SubjectType entity) implements SyncPacket {
    }

    record ImportedPacket() implements SyncPacket {
    }

    record AltsAutoBannedPacket(long banId, List<String> names) implements SyncPacket {

        public AltsAutoBannedPacket {
            names = List.copyOf(names);
        }
    }

    /**
     * A staff notice about something that happened on the sending instance and is no
     * punishment of its own (D45). The sender throttled it and told its own staff; receivers
     * only render it. Text is cut to bounds that keep every packet within the payload column.
     */
    sealed interface StaffNoticePacket extends SyncPacket {

        int MAX_NAME = Lengths.MAX_PLAYER_NAME;
        int MAX_COUNTRY = 64;
        /** Minecraft's own chat limit. */
        int MAX_MESSAGE = 256;
        int MAX_ALTS = 50;

        UUID uuid();

        String name();

        private static String boundName(final String name) {
            return Strings.truncate(name, MAX_NAME);
        }

        private static @Nullable String boundCountry(final @Nullable String country) {
            return country == null ? null : Strings.truncate(country, MAX_COUNTRY);
        }
    }

    record JoinAttemptPacket(long banId, UUID uuid, String name, @Nullable String countryOrNull)
            implements StaffNoticePacket {

        public JoinAttemptPacket {
            name = StaffNoticePacket.boundName(name);
            countryOrNull = StaffNoticePacket.boundCountry(countryOrNull);
        }

        public Optional<String> country() {
            return Optional.ofNullable(this.countryOrNull);
        }
    }

    /** {@code countryOrNull}: absent when the sender doesn't know the country. */
    record GeoIpAttemptPacket(UUID uuid, String name, @Nullable String countryOrNull)
            implements StaffNoticePacket {

        public GeoIpAttemptPacket {
            name = StaffNoticePacket.boundName(name);
            countryOrNull = StaffNoticePacket.boundCountry(countryOrNull);
        }

        public Optional<String> country() {
            return Optional.ofNullable(this.countryOrNull);
        }
    }

    record ChatAttemptPacket(long muteId, UUID uuid, String name, String message)
            implements StaffNoticePacket {

        public ChatAttemptPacket {
            name = StaffNoticePacket.boundName(name);
            message = Strings.truncate(message, MAX_MESSAGE);
        }
    }

    /**
     * {@code all}: what staff with {@code sakurabans.alts.viewhidden} and the console see;
     * {@code visibleOrNull}: what other staff see, absent when they aren't told.
     */
    record AltsJoinPacket(UUID uuid, String name, Alts all, @Nullable Alts visibleOrNull,
            @Nullable String countryOrNull) implements StaffNoticePacket {

        public AltsJoinPacket {
            name = StaffNoticePacket.boundName(name);
            countryOrNull = StaffNoticePacket.boundCountry(countryOrNull);
        }

        public Optional<Alts> visible() {
            return Optional.ofNullable(this.visibleOrNull);
        }

        public Optional<String> country() {
            return Optional.ofNullable(this.countryOrNull);
        }

        /** {@code count}: every alt found; {@code shown}: the ones listed, at most the limit. */
        public record Alts(int count, List<Alt> shown) {

            public Alts {
                Preconditions.checkArgument(count >= 0, "count");
                shown = List.copyOf(shown.subList(0, Math.min(shown.size(), MAX_ALTS)));
            }
        }

        public record Alt(String name, boolean punished) {

            public Alt {
                name = StaffNoticePacket.boundName(name);
            }
        }
    }

}
