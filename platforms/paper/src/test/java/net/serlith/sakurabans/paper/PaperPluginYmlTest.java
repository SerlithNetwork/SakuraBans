package net.serlith.sakurabans.paper;

import net.serlith.sakurabans.core.permission.Permissions;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

class PaperPluginYmlTest {

    @Test
    void everyPlayerMayListTheirOwnWarnings() throws IOException {
        final Map<String, Object> yaml;
        try (InputStream in =
                PaperPluginYmlTest.class.getResourceAsStream("/paper-plugin.yml")) {
            Assertions.assertThat(in).isNotNull();
            yaml = new Yaml().load(in);
        }

        @SuppressWarnings("unchecked")
        final Map<String, Object> permissions = (Map<String, Object>) yaml.get("permissions");
        Assertions.assertThat(permissions).hasSize(1)
                .containsKey(Permissions.LIST_WARNS_SELF);
        final Map<?, ?> node = (Map<?, ?>) permissions.get(Permissions.LIST_WARNS_SELF);
        Assertions.assertThat(node.get("default")).isIn(true, "true");
    }
}
