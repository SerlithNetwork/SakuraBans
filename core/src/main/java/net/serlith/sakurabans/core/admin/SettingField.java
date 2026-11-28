package net.serlith.sakurabans.core.admin;

import net.serlith.sakurabans.core.model.SettingType;
import org.jspecify.annotations.Nullable;

import java.util.List;

public record SettingField(String key, SettingType type, Object defaultValue, String description,
        List<String> options, @Nullable Double min, @Nullable Double max, boolean networkWide,
        boolean editable, boolean restartRequired) {

    public SettingField {
        options = List.copyOf(options);
    }
}
