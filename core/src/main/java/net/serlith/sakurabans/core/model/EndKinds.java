package net.serlith.sakurabans.core.model;

import com.google.common.collect.Sets;
import net.serlith.sakurabans.api.model.EndKind;

import java.util.Set;

public final class EndKinds {

    public static final Set<EndKind> WITHOUT_ACTOR =
            Sets.immutableEnumSet(EndKind.EXPIRED, EndKind.SUPERSEDED);

    private EndKinds() {
    }
}
