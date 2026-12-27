plugins {
    id("sakurabans.platform-conventions")
}

dependencies {
    implementation(project(":core"))

    compileOnly(libs.fidorial.api)
    compileOnly(libs.brigadier)
    implementation(libs.cloud.brigadier)

    testImplementation(libs.fidorial.api)
    testImplementation(libs.brigadier)
}

val shadedOnFidorial = setOf("com.google.guava", "com.google.code.gson", "org.geysermc.configurate")


val generateFidorialLibraries =
    tasks.register<GenerateFidorialLibraries>("generateFidorialLibraries") {
        val external = configurations.runtimeClasspath.map { classpath ->
            classpath.incoming.artifactView {
                componentFilter { it is ModuleComponentIdentifier }
            }.artifacts
        }
        jars.from(external.map { it.artifactFiles })
        coordinates = external.flatMap { it.resolvedArtifacts }
            .map { GenerateFidorialLibraries.coordinates(it) }
        excludedGroups = shadedOnFidorial + "net.kyori"
        excludedModules = configurations.compileClasspath
            .flatMap { it.incoming.resolutionResult.rootComponent }
            .map { GenerateFidorialLibraries.reachableFrom(it, "fr.fidorial:fidorial-api") }
        outputDirectory = layout.buildDirectory.dir("generated/resources/fidorialLibraries")
    }

sourceSets.main {
    resources.srcDir(generateFidorialLibraries)
}

val ownGroup = project.group.toString()

tasks {
    shadowJar {
        filesMatching("META-INF/services/**") {
            duplicatesStrategy = DuplicatesStrategy.INCLUDE
        }
        mergeServiceFiles()

        dependencies {
            exclude { it.moduleGroup != ownGroup && it.moduleGroup !in shadedOnFidorial }
        }
        val libs = "net.serlith.sakurabans.libs"
        relocate("com.google.common", "$libs.guava")
        relocate("com.google.thirdparty", "$libs.guava.thirdparty")
        relocate("com.google.gson", "$libs.gson")
        relocate("org.spongepowered.configurate", "$libs.configurate")
        relocate("org.geysermc.configurate", "$libs.configurate.geysermc")
    }

    processResources {
        val props = mapOf("version" to project.version)
        inputs.properties(props)
        filesMatching("fidorial.json") {
            expand(props)
        }
    }
}