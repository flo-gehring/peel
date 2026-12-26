plugins {
    application
}

version = rootProject.version

repositories {
    mavenCentral()
}

dependencies {
    implementation(project(":")) {
        // Core already ships the generated parser. Only the ANTLR runtime is needed here.
        exclude(group = "org.antlr", module = "antlr4")
    }
    implementation("com.fasterxml.jackson.core:jackson-databind:2.21.2")
    testImplementation(platform("org.junit:junit-bom:5.10.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(22)
    }
}

application {
    applicationName = "peel"
    mainClass = "de.flogehring.peel.cli.PeelCli"
}

distributions {
    main {
        distributionBaseName = "peel-cli"
    }
}

tasks.jar {
    manifest.attributes["Implementation-Version"] = project.version.toString()
}

tasks.test {
    useJUnitPlatform()
}
