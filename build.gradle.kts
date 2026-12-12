plugins { java }

group = "xyz.benjilabs"
version = file("src/main/resources/plugin.yml").readLines()
    .single { it.startsWith("version: ") }.substringAfter(": ").trim().trim('\'')

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

java { toolchain.languageVersion.set(JavaLanguageVersion.of(25)) }
tasks.withType<JavaCompile>().configureEach { options.encoding = "UTF-8" }

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.4.build.64-alpha")
    testImplementation("io.papermc.paper:paper-api:26.4.build.64-alpha")
}

tasks.jar {
    manifest.attributes("Implementation-Vendor" to "BenjiLabs", "Implementation-Version" to project.version)
}

// The project uses standalone assertion checks instead of a JUnit engine.
tasks.test { enabled = false }
val checks = mapOf(
    "pluginCheck" to "xyz.benjilabs.toolstats.ToolStatsCheck",
    "releaseCheck" to "xyz.benjilabs.toolstats.ReleaseCheck",
)
checks.forEach { (taskName, entry) ->
    val runCheck = tasks.register<JavaExec>(taskName) {
        dependsOn(tasks.testClasses)
        classpath = sourceSets["test"].runtimeClasspath
        mainClass.set(entry)
        enableAssertions = true
    }
    tasks.check { dependsOn(runCheck) }
}
