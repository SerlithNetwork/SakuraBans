package net.serlith.sakurabans.api.allow;

import net.serlith.sakurabans.api.model.KnownAddress;

/**
 * An allow-listed address, for example a shared school or café network. It links no accounts,
 * and address punishments of other accounts don't spread through it. The entry is matched by
 * its {@link #hash()}, so it keeps working when the address itself was redacted
 * ({@link #address()} empty). Implemented by SakuraBans; don't implement it.
 */
public non-sealed interface AllowedAddress extends AllowEntry, KnownAddress {
}
