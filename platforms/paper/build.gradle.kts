plugins {
    id("sakurabans.platform-conventions")
    alias(libs.plugins.run.paper)
}

dependencies {
    implementation(project(":core"))
    implementation(libs.cloud.brigadier)
    compileOnly(libs.paper.api)
    compileOnly(libs.placeholderapi)
    testImplementation(libs.paper.api)
    testImplementation(libs.placeholderapi)
    testImplementation(libs.miniplaceholders.api) {
        isTransitive = false
    }
}

val shadedOnPaper = setOf("com.google.guava", "com.google.code.gson", "org.geysermc.configurate")

val generatePaperLibraries = tasks.register<GeneratePaperLibraries>("generatePaperLibraries") {
    libraries = configurations.runtimeClasspath
        .flatMap { it.incoming.resolutionResult.rootComponent }
        .map { root ->
            GeneratePaperLibraries.directLibraries(root)
                .filterNot { it.substringBefore(':') in shadedOnPaper }
        }
    outputDirectory = layout.buildDirectory.dir("generated/resources/paperLibraries")
}

sourceSets.main {
    resources.srcDir(generatePaperLibraries)
}

val ownGroup = project.group.toString()

tasks {
    shadowJar {
        // Our own classes, Guava, Gson and Configurate; every other library is resolved by
        // SakuraBansPaperLoader.
        dependencies {
            exclude { it.moduleGroup != ownGroup && it.moduleGroup !in shadedOnPaper }
        }
        // Configurate's service file, under its relocated name.
        filesMatching("META-INF/services/**") {
            duplicatesStrategy = DuplicatesStrategy.INCLUDE
        }
        mergeServiceFiles()
        val libs = "net.serlith.sakurabans.libs"
        relocate("com.google.common", "$libs.guava")
        relocate("com.google.thirdparty", "$libs.guava.thirdparty")
        relocate("com.google.gson", "$libs.gson")
        relocate("org.spongepowered.configurate", "$libs.configurate")
        relocate("org.geysermc.configurate", "$libs.configurate.geysermc")
        // geantyref stays a library: our command code hands its TypeTokens to Cloud, which is a
        // library too. net.kyori:option comes from the server (Paper 26.4.1 ships 1.1.0).
    }

    runServer {
        minecraftVersion("26.4.1")
        jvmArgs("-Xms2G", "-Xmx2G", "-Dcom.mojang.eula.agree=true")
    }

    processResources {
        val props = mapOf("version" to project.version)
        inputs.properties(props)
        filesMatching("paper-plugin.yml") {
            expand(props)
        }
    }
}
