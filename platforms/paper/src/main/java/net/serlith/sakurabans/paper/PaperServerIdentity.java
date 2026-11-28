package net.serlith.sakurabans.paper;

import net.serlith.sakurabans.core.platform.ServerIdentity;

import java.util.List;
import java.util.Set;

final class PaperServerIdentity implements ServerIdentity {

    @Override
    public Set<String> backends() {
        return Set.of();
    }

    @Override
    public List<String> fallbackServers() {
        return List.of();
    }
}
