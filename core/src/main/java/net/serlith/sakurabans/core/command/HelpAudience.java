package net.serlith.sakurabans.core.command;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.audience.ForwardingAudience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.event.ClickEvent;

import java.util.List;

/**
 * Cloud's help makes each line run the help of the line's whole syntax. With the flags of a
 * punishment command that is longer than the 256 characters a server reads from a chat command,
 * and the client that clicks it is disconnected. The help finds the same command without the
 * flags, so the click leaves them out.
 */
final class HelpAudience implements ForwardingAudience.Single {

    // How Cloud's syntax formatter opens the flags, which always come last.
    private static final String FLAGS = " [--";

    private final Audience audience;

    HelpAudience(final Audience audience) {
        this.audience = audience;
    }

    @Override
    public Audience audience() {
        return this.audience;
    }

    @Override
    public void sendMessage(final Component message) {
        this.audience.sendMessage(withoutFlags(message));
    }

    @Override
    public void sendMessage(final ComponentLike message) {
        this.sendMessage(message.asComponent());
    }

    static Component withoutFlags(final Component component) {
        Component result = component;
        final ClickEvent<?> click = component.clickEvent();
        if (click != null && click.action() == ClickEvent.Action.RUN_COMMAND
                && click.payload() instanceof ClickEvent.Payload.Text text) {
            final int flags = text.value().indexOf(FLAGS);
            if (flags >= 0) {
                result = result.clickEvent(
                        ClickEvent.runCommand(text.value().substring(0, flags)));
            }
        }
        final List<Component> children = component.children();
        if (children.isEmpty()) {
            return result;
        }
        return result.children(children.stream().map(HelpAudience::withoutFlags).toList());
    }

}
