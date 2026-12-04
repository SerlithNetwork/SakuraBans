package net.serlith.sakurabans.core.command.module;

/** {@code notifications.silent-by-default: false}, the default. */
class VisibilityLoudByDefaultTest extends VisibilityResolutionTest {

    @Override
    boolean silentByDefault() {
        return false;
    }
}
