plugins {
    id("java")
    id("maven-publish")
}

// Toolchains:
java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

// Dependencies:
repositories {
    mavenCentral()
    maven {
        url = uri("https://repo.darragh.website/releases")
    }
}

val annotationImplementation: Configuration by configurations.creating {
    configurations.compileOnly.get().extendsFrom(this)
    configurations.annotationProcessor.get().extendsFrom(this)
    configurations.testCompileOnly.get().extendsFrom(this)
    configurations.testAnnotationProcessor.get().extendsFrom(this)
}

dependencies {
    annotationImplementation("org.projectlombok:lombok:1.18.34")

    implementation("me.darragh:event-bus:1.0.5")
    implementation("org.ow2.asm:asm:9.10")

    compileOnly("org.slf4j:slf4j-api:2.0.18")
    compileOnly("org.jetbrains:annotations:26.1.0")

    testImplementation("org.slf4j:slf4j-simple:2.0.18")
    testImplementation("it.unimi.dsi:fastutil:8.5.18")
}

// Tasks:
tasks.compileJava {
    options.encoding = "UTF-8"
}

tasks.javadoc {
    options {
        this as StandardJavadocDocletOptions
        addStringOption("tag", "apiNote:a:API Note:")
    }
}

tasks.register<Jar>("sourcesJar") {
    archiveClassifier.set("sources")
    from(sourceSets.main.get().allSource)
}

tasks.register<Jar>("javadocJar") {
    archiveClassifier.set("javadoc")
    from(tasks.javadoc)
}

// Publishing:
publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            from(components["java"])
            groupId = "me.darragh"
            artifactId = "asm-event-bus"
            version = project.version.toString()

            pom {
                name.set("asm-event-bus")
                description.set("A bytecode generating event bus for Java")
                url.set("https://github.com/darraghd493/event-bus")
                properties.set(mapOf(
                    "java.version" to "25",
                    "project.build.sourceEncoding" to "UTF-8",
                    "project.reporting.outputEncoding" to "UTF-8"
                ))
                licenses {
                    license {
                        name.set("MIT License")
                        url.set("https://github.com/darraghd493/asm-event-bus/blob/main/LICENSE")
                    }
                }
                developers {
                    developer {
                        id.set("darraghd493")
                        name.set("Darragh")
                    }
                }
                organization {
                    name.set("darragh.website")
                    url.set("https://darragh.website")
                }
                scm {
                    connection.set("scm:git:git://github.com/darraghd493/asm-event-bus.git")
                    developerConnection.set("scm:git:ssh://github.com/darraghd493/asm-event-bus.git")
                    url.set("https://github.com/darraghd493/asm-event-bus")
                }
            }

            java {
                withSourcesJar()
                withJavadocJar()
            }
        }
    }

    repositories {
        mavenLocal()
        maven {
            name = "darraghsRepo"
            url = uri("https://repo.darragh.website/releases")
            credentials {
                username = System.getenv("REPO_TOKEN")
                password = System.getenv("REPO_SECRET")
            }
            authentication {
                create<BasicAuthentication>("basic")
            }
        }
    }
}
