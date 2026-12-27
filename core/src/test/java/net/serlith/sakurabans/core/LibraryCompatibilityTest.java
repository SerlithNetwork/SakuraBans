package net.serlith.sakurabans.core;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.geysermc.configurate.yaml.BlankLineStyle;
import org.geysermc.configurate.yaml.NodeStyle;
import org.geysermc.configurate.yaml.YamlConfigurationLoader;
import org.jooq.SQLDialect;
import org.jooq.conf.ParamType;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Driver;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The library behaviour proved on the platforms that a plain classpath can reproduce.
 * Packaging itself (relocation, class loaders) is only visible on runServer and runVelocity.
 */
class LibraryCompatibilityTest {

    private static final Map<Class<? extends Driver>, String> DRIVERS = Map.of(
            org.h2.Driver.class, "jdbc:h2:mem:",
            org.mariadb.jdbc.Driver.class, "jdbc:mariadb://localhost/sakurabans",
            com.mysql.cj.jdbc.Driver.class, "jdbc:mysql://localhost/sakurabans",
            org.postgresql.Driver.class, "jdbc:postgresql://localhost/sakurabans");

    @ParameterizedTest
    @EnumSource(value = SQLDialect.class, names = {"H2", "MARIADB", "MYSQL", "POSTGRES"})
    void jooqRendersEverySupportedDialect(final SQLDialect dialect) {
        final String sql = DSL.using(dialect)
                .select(DSL.field(DSL.name("id")))
                .from(DSL.table(DSL.name("sb_check")))
                .where(DSL.field(DSL.name("id")).eq(1))
                .getSQL(ParamType.INLINED);

        assertThat(sql).containsIgnoringCase("sb_check").endsWith("= 1");
    }

    @Test
    void everyDriverAcceptsItsUrlWithoutDriverManager() throws Exception {
        for (final Map.Entry<Class<? extends Driver>, String> entry : DRIVERS.entrySet()) {
            final Driver driver = entry.getKey().getDeclaredConstructor().newInstance();

            assertThat(driver.acceptsURL(entry.getValue())).as(entry.getValue()).isTrue();
        }
    }

    @Test
    void hikariRunsJooqOnH2() {
        final HikariConfig config = new HikariConfig();
        config.setDriverClassName(org.h2.Driver.class.getName());
        config.setJdbcUrl("jdbc:h2:mem:sakurabans_library_test");
        config.setMaximumPoolSize(1);
        try (HikariDataSource dataSource = new HikariDataSource(config)) {
            final Integer one = DSL.using(dataSource, SQLDialect.H2)
                    .selectOne()
                    .fetchOne(0, Integer.class);

            assertThat(one).isEqualTo(1);
        }
    }

    @Test
    void configurateWritesCommentsAndKeepsTheUsersOnes(@TempDir final Path directory)
            throws Exception {
        final Path file = directory.resolve("check.yml");
        Files.writeString(file, "# mine\nother: 1\n\nlast: 2\n");
        final YamlConfigurationLoader loader = YamlConfigurationLoader.builder()
                .path(file)
                .nodeStyle(NodeStyle.BLOCK)
                .indent(2)
                .blankLineStyle(BlankLineStyle.KEEP)
                .build();
        final CommentedConfigurationNode node = loader.load();
        node.node("greeting").set(CheckConfig.class, new CheckConfig());

        loader.save(node);

        // GeyserMC's fork writes @Comment in YAML and keeps the file's comments and blank lines.
        assertThat(Files.readString(file)).isEqualTo("# mine\nother: 1\n\nlast: 2\ngreeting:\n"
                + "  # This comment is written.\n  greeting: hello\n");
        assertThat(loader.load().node("greeting").get(CheckConfig.class).greeting)
                .isEqualTo("hello");
    }

    @ConfigSerializable
    static final class CheckConfig {

        @Comment("This comment is written.")
        private String greeting = "hello";
    }
}
