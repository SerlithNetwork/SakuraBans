package net.serlith.sakurabans.fidorial;

import fr.fidorial.command.CommandSource;
import net.serlith.sakurabans.core.command.CommandActor;
import org.incendo.cloud.SenderMapper;

final class FidorialSenderMapper implements SenderMapper<CommandSource, CommandActor> {

    @Override
    public CommandActor map(final CommandSource base) {
        return new FidorialCommandActor(base);
    }

    @Override
    public CommandSource reverse(final CommandActor mapped) {
        return ((FidorialCommandActor) mapped).source();
    }

}
