import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
    id("sakurabans.java-conventions")
    id("com.gradleup.shadow")
}

// The jar a server owner installs: SakuraBans-Paper-1.0.0-alpha.3.jar.
base {
    archivesName = "SakuraBans-" + project.name.replaceFirstChar { it.uppercase() }
}

configurations.configureEach {
    resolutionStrategy.capabilitiesResolution.withCapability("org.spongepowered:configurate-core") {
        candidates.firstOrNull { (it.id as? ModuleComponentIdentifier)?.group == "org.geysermc.configurate" }
            ?.let { select(it) }
    }
}

tasks.named<Jar>("jar") {
    archiveClassifier = "thin"
}

tasks.named<ShadowJar>("shadowJar") {
    archiveClassifier = ""
}

tasks.named("build") {
    dependsOn(tasks.named("shadowJar"))
}
