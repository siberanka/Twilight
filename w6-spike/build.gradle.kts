plugins {
    java
}

// Dev-only W6 spike (not part of the release artifacts): a Paper plugin that registers one hand-made Bedrock
// custom entity through Geyser's public API and exposes /w6 test commands.
dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT") { isTransitive = false }
    compileOnly("org.geysermc.geyser:api:2.11.3-SNAPSHOT") { isTransitive = false }
    compileOnly("org.cloudburstmc.math:api:2.0") { isTransitive = false }
    compileOnly("org.cloudburstmc.math:immutable:2.0") { isTransitive = false }
    compileOnly("net.kyori:adventure-api:4.17.0") { isTransitive = false }
    compileOnly("net.kyori:adventure-key:4.17.0") { isTransitive = false }
    compileOnly("org.jetbrains:annotations:24.1.0")
    compileOnly("org.geysermc.api:base-api:1.0.3") { isTransitive = false }
    compileOnly("org.geysermc.event:events:1.1-SNAPSHOT") { isTransitive = false }
    compileOnly("com.google.guava:guava:33.3.1-jre") { isTransitive = false }
    compileOnly("com.google.code.gson:gson:2.11.0") { isTransitive = false }
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 21
}

tasks.jar {
    archiveFileName = "W6Spike.jar"
}
