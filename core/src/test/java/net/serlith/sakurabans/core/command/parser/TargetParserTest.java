package net.serlith.sakurabans.core.command.parser;

import net.serlith.sakurabans.core.model.TargetInput;
import net.serlith.sakurabans.core.util.Cidrs;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.UUID;

class TargetParserTest {

    @Test
    void recognisesEveryKindOfTarget() {
        final UUID uuid = UUID.fromString("8667ba71-b85a-4004-af54-457a9734eed7");

        Assertions.assertThat(TargetParser.parse("#42")).contains(new TargetInput.IdInput(42));
        Assertions.assertThat(TargetParser.parse("8667ba71b85a4004af54457a9734eed7"))
                .contains(new TargetInput.UuidInput(uuid));
        Assertions.assertThat(TargetParser.parse("203.0.113.7")).contains(
                new TargetInput.AddressInput(InetAddresses.parseLiteral("203.0.113.7")
                        .orElseThrow()));
        Assertions.assertThat(TargetParser.parse("10.0.*.*")).contains(
                new TargetInput.RangeInput(Cidrs.parse("10.0.0.0/16").orElseThrow()));
        Assertions.assertThat(TargetParser.parse("Steve_99"))
                .contains(new TargetInput.NameInput("Steve_99"));
    }

    @Test
    void namesArePrintableAsciiWithoutSpaces() {
        for (final String name : new String[] {".D_dot", "D-dash", "D.dot", "-D_dash", "a!b",
                "x".repeat(16)}) {
            Assertions.assertThat(TargetParser.parse(name)).as(name)
                    .contains(new TargetInput.NameInput(name));
        }
    }

    @Test
    void idsUuidsAddressesAndRangesWinOverNames() {
        // Each is 1-16 printable characters, so it could be a name too.
        Assertions.assertThat(TargetParser.parse("#42")).contains(new TargetInput.IdInput(42));
        Assertions.assertThat(TargetParser.parse("10.0.0.1")).get()
                .isInstanceOf(TargetInput.AddressInput.class);
        Assertions.assertThat(TargetParser.parse("::1")).get()
                .isInstanceOf(TargetInput.AddressInput.class);
        Assertions.assertThat(TargetParser.parse("10.0.0.0/8")).get()
                .isInstanceOf(TargetInput.RangeInput.class);
        Assertions.assertThat(TargetParser.parse("10.*.*.*")).get()
                .isInstanceOf(TargetInput.RangeInput.class);
        // What starts as an id or looks like a range is that or nothing, never a name.
        Assertions.assertThat(TargetParser.parse("#name")).isEmpty();
        Assertions.assertThat(TargetParser.parse("10.0.0.0/99")).isEmpty();
        Assertions.assertThat(TargetParser.parse("a/b")).isEmpty();
        Assertions.assertThat(TargetParser.parse("a*b")).isEmpty();
    }

    @Test
    void rejectsWhatIsNoTarget() {
        Assertions.assertThat(TargetParser.parse("#0")).isEmpty();
        Assertions.assertThat(TargetParser.parse("#abc")).isEmpty();
        Assertions.assertThat(TargetParser.parse("10.*.1.*")).isEmpty();
        Assertions.assertThat(TargetParser.parse("not a name")).isEmpty();
        Assertions.assertThat(TargetParser.parse("ünicode")).isEmpty();
        Assertions.assertThat(TargetParser.parse("")).isEmpty();
        Assertions.assertThat(TargetParser.parse("x".repeat(17))).isEmpty();
    }
}
