plugins {
    id("sakurabans.platform-conventions")
    id("net.fabricmc.fabric-loom")
}

dependencies {
    minecraft("com.mojang:minecraft:${libs.versions.minecraft.get()}")
    implementation(project(":core"))

    compileOnly(libs.fabric.loader)
    compileOnly(libs.fabric.api)

    compileOnly(libs.adventure.platform.fabric)
    compileOnly(libs.cloud.fabric)
}

val shadedOnFabric = setOf(
    project.group.toString(),
    "com.google.guava",
    "com.google.code.gson",
    "org.jooq",
    "io.r2dbc",
    "org.reactivestreams",
    "com.zaxxer",
    "com.github.ben-manes.caffeine",
    "org.spongepowered",
    "com.h2database",
    "org.mariadb.jdbc",
    "com.mysql",
    "com.google.protobuf",
    "org.postgresql",
    "org.hsqldb",
    "com.maxmind.db",
)

val shadedUnrelocated = setOf("org.incendo:cloud-minecraft-extras")

tasks {
    shadowJar {
        filesMatching("META-INF/services/**") {
            duplicatesStrategy = DuplicatesStrategy.INCLUDE
        }
        mergeServiceFiles()

        dependencies {
            exclude {
                it.moduleGroup !in shadedOnFabric
                        && "${it.moduleGroup}:${it.moduleName}" !in shadedUnrelocated
            }
        }
        val libs = "net.serlith.sakurabans.libs"
        relocate("com.google.common", "$libs.guava")
        relocate("com.google.thirdparty", "$libs.guava.thirdparty")
        relocate("com.google.gson", "$libs.gson")
        relocate("org.jooq", "$libs.jooq")
        relocate("io.r2dbc", "$libs.r2dbc")
        relocate("org.reactivestreams", "$libs.reactivestreams")
        relocate("com.zaxxer.hikari", "$libs.hikari")
        relocate("com.github.benmanes.caffeine", "$libs.caffeine")
        relocate("org.spongepowered.configurate", "$libs.configurate")
        relocate("org.h2", "$libs.h2")
        relocate("org.mariadb.jdbc", "$libs.mariadb")
        relocate("com.mysql", "$libs.mysql")
        relocate("com.google.protobuf", "$libs.protobuf")
        relocate("org.postgresql", "$libs.postgresql")
        relocate("org.hsqldb", "$libs.hsqldb")
        relocate("com.maxmind", "$libs.maxmind")
    }

    processResources {
        val props = mapOf("version" to project.version)
        inputs.properties(props)
        filesMatching("fabric.mod.json") {
            expand(props)
        }
    }
}
