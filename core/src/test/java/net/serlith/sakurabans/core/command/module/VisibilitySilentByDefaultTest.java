package net.serlith.sakurabans.core.command.module;

/** {@code notifications.silent-by-default: true}. */
class VisibilitySilentByDefaultTest extends VisibilityResolutionTest {

    @Override
    boolean silentByDefault() {
        return true;
    }
}
