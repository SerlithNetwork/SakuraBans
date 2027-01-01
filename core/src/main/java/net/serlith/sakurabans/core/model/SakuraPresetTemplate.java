package net.serlith.sakurabans.core.model;

import com.google.common.base.Preconditions;
import net.serlith.sakurabans.api.model.Scope;
import net.serlith.sakurabans.api.template.PresetTemplate;
import net.serlith.sakurabans.api.template.TemplateDisplay;
import net.serlith.sakurabans.api.template.TemplateDuration;
import net.serlith.sakurabans.api.template.TemplateType;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Made by {@link TemplateBuilder}, which validates it. */
public record SakuraPresetTemplate(
        String name,
        TemplateType type,
        TemplateDuration duration,
        boolean shadow,
        @Nullable Scope scopeOrNull,
        String reason,
        boolean permissionRequired,
        List<String> actions,
        Map<String, Integer> groups,
        @Nullable String messageOrNull,
        @Nullable String broadcastOrNull,
        TemplateDisplay display,
        @Nullable Boolean silentOrNull,
        @Nullable Scope variantOrNull) implements PresetTemplate {

    public SakuraPresetTemplate {
        Preconditions.checkNotNull(name, "name");
        Preconditions.checkNotNull(type, "type");
        Preconditions.checkNotNull(duration, "duration");
        Preconditions.checkNotNull(reason, "reason");
        Preconditions.checkNotNull(display, "display");
        actions = List.copyOf(actions);
        groups = Map.copyOf(groups);
    }

    @Override
    public Optional<Boolean> silent() {
        return Optional.ofNullable(this.silentOrNull);
    }

    @Override
    public Optional<Scope> variant() {
        return Optional.ofNullable(this.variantOrNull);
    }

    @Override
    public Optional<Scope> scope() {
        return Optional.ofNullable(this.scopeOrNull);
    }

    @Override
    public Optional<String> message() {
        return Optional.ofNullable(this.messageOrNull);
    }

    @Override
    public Optional<String> broadcast() {
        return Optional.ofNullable(this.broadcastOrNull);
    }
}
