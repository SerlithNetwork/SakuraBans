package net.serlith.sakurabans.core.alts;

import net.serlith.sakurabans.api.allow.AllowedAddress;
import net.serlith.sakurabans.api.model.AddressStrictness;
import net.serlith.sakurabans.api.model.KnownAddress;
import net.serlith.sakurabans.api.player.AltEntry;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.List;

/** Alts and the allow list match addresses by their hash, so redaction changes nothing. */
class AddressHashesTest extends ServiceTest {

    private InetAddress shared;

    @BeforeEach
    void fixture() throws Exception {
        this.shared = InetAddress.getByName("198.51.100.70");
        this.players.recordConnection(STEVE, "Steve", this.now.get(), this.shared, null).join();
        this.players.recordConnection(ALEX, "Alex", this.now.get(), this.shared, null).join();
    }

    private void redact() {
        this.read(dsl -> dsl.update(SakuraTables.ADDRESSES)
                .setNull(SakuraTables.ADDRESSES.ADDRESS)
                .where(SakuraTables.ADDRESSES.HASH.eq(this.hasher.hash(this.shared)))
                .execute());
    }

    private List<AltEntry> alts() {
        return this.altService.alts(STEVE, AddressStrictness.NORMAL).join();
    }

    @Test
    void redactedAddressStillLinksAndShowsItsHash() {
        this.redact();

        Assertions.assertThat(this.alts()).singleElement().satisfies(alt -> {
            Assertions.assertThat(alt.account().uuid()).isEqualTo(ALEX);
            Assertions.assertThat(alt.sharedAddresses()).singleElement().satisfies(address -> {
                Assertions.assertThat(address.address()).isEmpty();
                Assertions.assertThat(address.hash()).isEqualTo(this.hasher.hex(this.shared));
            });
        });
        Assertions.assertThat(this.players.accountsAt(this.shared).join()).hasSize(2);
        Assertions.assertThat(this.players.addresses(STEVE).join()).singleElement()
                .extracting(KnownAddress::redacted).isEqualTo(true);
    }

    @Test
    void redactedAllowListedAddressStillCounts() {
        this.allowList.allow(this.shared, MODERATOR, null).join();
        Assertions.assertThat(this.alts()).as("an allow-listed address links nobody").isEmpty();

        this.redact();
        this.allowList.reload().join();

        Assertions.assertThat(this.allowList.entries()).singleElement()
                .isInstanceOfSatisfying(AllowedAddress.class, entry -> {
                    Assertions.assertThat(entry.address()).isEmpty();
                    Assertions.assertThat(entry.hash()).isEqualTo(this.hasher.hex(this.shared));
                });
        Assertions.assertThat(this.allowList.isAllowed(this.shared)).isTrue();
        Assertions.assertThat(this.alts()).isEmpty();

        // Removing it by its address works on the hash too.
        Assertions.assertThat(this.allowList.disallow(this.shared, MODERATOR).join()).isTrue();
        Assertions.assertThat(this.alts()).hasSize(1);
    }

    @Test
    void allowingRedactedAddressGivesItsAddressBack() {
        this.redact();

        this.allowList.allow(this.shared, MODERATOR, null).join();

        Assertions.assertThat(this.allowList.entries()).singleElement()
                .isInstanceOfSatisfying(AllowedAddress.class, entry ->
                        Assertions.assertThat(entry.address()).contains(this.shared));
    }
}
