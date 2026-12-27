import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.xpath.XPathFactory

plugins {
    id("com.diffplug.spotless") version "8.12.0" apply false
}

// page.poli:sdk is not taken from the registry: it is built from the sdk-java commit that sdk.pin
// names and installed in the local Maven repository, before anything resolves it. The first build of
// a commit needs git and the network. Nothing goes to stdout: CI reads what `gradlew -q` prints.
val sdkCommit = file("sdk.pin").readText().trim()
require(sdkCommit.matches(Regex("[0-9a-f]{40}"))) { "sdk.pin must hold a 40-hex sdk-java commit" }

fun runForSdk(
    directory: File,
    log: File,
    vararg command: String,
) {
    val process =
        ProcessBuilder(*command)
            .directory(directory)
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(log))
    process.environment()["JAVA_HOME"] = System.getProperty("java.home")
    // Set inside a git hook, these would point git at this repository instead of the SDK checkout.
    process.environment().keys.removeAll(setOf("GIT_DIR", "GIT_WORK_TREE", "GIT_INDEX_FILE"))
    if (process.start().waitFor() != 0) {
        val tail = log.readLines().takeLast(40).joinToString("\n")
        throw GradleException("Building page.poli:sdk $sdkCommit failed: ${command.joinToString(" ")}\n$tail")
    }
}

val localRepository = repositories.mavenLocal()
val localRepositoryDirectory = file(localRepository.url)
repositories.remove(localRepository)

// Names the commit the installed SDK was built from, and the version that commit's POM gives it.
val installedSdk = localRepositoryDirectory.resolve("page/poli/sdk/sdk.commit")

fun installedRecord(): List<String> = if (installedSdk.isFile) installedSdk.readText().split(" ") else emptyList()

if (installedRecord().firstOrNull() != sdkCommit || installedRecord().size != 2) {
    // An install that fails part way must not leave the previous record standing.
    installedSdk.delete()
    val checkout = file("build/sdk-java").apply { mkdirs() }
    val log = file("build/sdk-java.log").apply { writeText("") }
    logger.info("Building page.poli:sdk from sdk-java $sdkCommit (log: $log)")
    runForSdk(checkout, log, "git", "init", "--quiet")
    runForSdk(checkout, log, "git", "fetch", "--depth", "1", "https://github.com/poli-page/sdk-java.git", sdkCommit)
    runForSdk(checkout, log, "git", "checkout", "--quiet", "--force", "FETCH_HEAD")
    val windows = System.getProperty("os.name").startsWith("Windows")
    val maven = if (windows) arrayOf("cmd", "/c", "mvnw.cmd") else arrayOf("sh", "mvnw")
    runForSdk(
        checkout,
        log,
        *maven,
        "--batch-mode",
        "--no-transfer-progress",
        "-Dmaven.repo.local=$localRepositoryDirectory",
        "-Dmaven.test.skip=true",
        "-Djacoco.skip=true",
        "clean",
        "install",
    )
    val pom = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(checkout.resolve("pom.xml"))
    val version = XPathFactory.newInstance().newXPath().evaluate("/project/version", pom)
    installedSdk.writeText("$sdkCommit $version")
}
val pinnedSdkVersion = installedRecord()[1]

allprojects {
    // The local repository can still hold an SDK of another version, from an earlier pin: a build
    // that asks for any version but the pinned commit's fails instead of resolving it.
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "page.poli" && requested.name == "sdk" && requested.version != pinnedSdkVersion) {
                throw GradleException(
                    "page.poli:sdk:${requested.version} is asked for, but sdk.pin ($sdkCommit) is $pinnedSdkVersion",
                )
            }
        }
    }

    group = rootProject.group
    version = rootProject.version

    repositories {
        mavenCentral()
        // The SDK installed above, and nothing else, comes from the local Maven repository.
        exclusiveContent {
            forRepository { mavenLocal() }
            filter { includeModule("page.poli", "sdk") }
        }
    }
}

subprojects {
    apply(plugin = "java-library")
    apply(plugin = "io.spring.dependency-management")
    apply(plugin = "com.diffplug.spotless")
    apply(plugin = "jacoco")

    extensions.configure<JavaPluginExtension> {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(17))
        }
        withJavadocJar()
        withSourcesJar()
    }

    extensions.configure<io.spring.gradle.dependencymanagement.dsl.DependencyManagementExtension> {
        imports {
            mavenBom("org.springframework.boot:spring-boot-dependencies:${rootProject.properties["springBootVersion"]}")
        }
    }

    extensions.configure<com.diffplug.gradle.spotless.SpotlessExtension> {
        java {
            googleJavaFormat("1.22.0")
            removeUnusedImports()
            trimTrailingWhitespace()
            endWithNewline()
            target("src/**/*.java")
        }
        kotlinGradle {
            ktlint("1.3.1")
            target("*.gradle.kts", "**/*.gradle.kts")
        }
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(17)
        options.compilerArgs.addAll(listOf("-Xlint:all", "-Xlint:-processing", "-Werror"))
    }

    // Gradle 9 no longer puts the JUnit Platform launcher on the test runtime classpath itself.
    dependencies {
        "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        // The contract tests fetch their check script at the commit this file names.
        inputs.file(rootProject.file("api-contract.pin")).withPathSensitivity(PathSensitivity.NONE)
        testLogging {
            events("passed", "failed", "skipped")
            showStandardStreams = false
        }
        // The coverage report (the XML that CI uploads to Codecov) follows every test run.
        finalizedBy("jacocoTestReport")
    }

    tasks.withType<JacocoReport>().configureEach {
        reports {
            xml.required.set(true)
            html.required.set(false)
        }
    }
}

// Published to Maven Central: the two starters and the module they share. The example apps are not.
val publishedModules =
    mapOf(
        "poli-page-spring-boot-autoconfigure" to "Poli Page Spring Boot auto-configuration",
        "poli-page-spring-boot-starter" to "Poli Page Spring Boot starter (MVC)",
        "poli-page-spring-boot-starter-webflux" to "Poli Page Spring Boot starter (WebFlux)",
    )

// The modules are written here in Maven repository layout, then zipped into the bundle that the
// release workflow uploads to the Central Portal.
val centralStaging = layout.buildDirectory.dir("central-staging")

val cleanCentralStaging by tasks.registering(Delete::class) {
    delete(centralStaging)
}

configure(subprojects.filter { it.name in publishedModules }) {
    apply(plugin = "maven-publish")
    apply(plugin = "signing")

    // The io.spring.dependency-management plugin would import the build's Spring Boot BOM into the
    // published POM. The POM lists resolved versions instead (versionMapping below), and the
    // application's own Spring Boot dependency management picks the versions it runs.
    extensions.configure<io.spring.gradle.dependencymanagement.dsl.DependencyManagementExtension> {
        generatedPomCustomization { enabled(false) }
    }

    // The test fixtures (stubbed API, contract runner) are for this repository's tests only.
    plugins.withId("java-test-fixtures") {
        val java = components["java"] as AdhocComponentWithVariants
        configurations
            .matching { it.name.startsWith("testFixtures") && it.isCanBeConsumed }
            .all { java.withVariantsFromConfiguration(this) { skip() } }
    }

    extensions.configure<PublishingExtension> {
        publications {
            create<MavenPublication>("maven") {
                from(components["java"])
                versionMapping {
                    usage("java-api") { fromResolutionOf("runtimeClasspath") }
                    usage("java-runtime") { fromResolutionResult() }
                }
                pom {
                    name.set(publishedModules.getValue(project.name))
                    description.set(provider { project.description })
                    url.set("https://github.com/poli-page/spring-boot")
                    inceptionYear.set("2026")
                    organization {
                        name.set("Poli Page")
                        url.set("https://poli.page")
                    }
                    licenses {
                        license {
                            name.set("MIT License")
                            url.set("https://opensource.org/licenses/MIT")
                            distribution.set("repo")
                        }
                    }
                    developers {
                        developer {
                            id.set("poli-page")
                            name.set("Poli Page")
                            email.set("contact@poli.page")
                            organization.set("Poli Page")
                            organizationUrl.set("https://poli.page")
                        }
                    }
                    scm {
                        connection.set("scm:git:https://github.com/poli-page/spring-boot.git")
                        developerConnection.set("scm:git:git@github.com:poli-page/spring-boot.git")
                        url.set("https://github.com/poli-page/spring-boot")
                        tag.set("v${project.version}")
                    }
                    issueManagement {
                        system.set("GitHub")
                        url.set("https://github.com/poli-page/spring-boot/issues")
                    }
                    ciManagement {
                        system.set("GitHub Actions")
                        url.set("https://github.com/poli-page/spring-boot/actions")
                    }
                }
            }
        }
        repositories {
            maven {
                name = "centralStaging"
                url = uri(centralStaging)
            }
        }
    }

    // Signs only when the release workflow passes the key (ORG_GRADLE_PROJECT_signingKey and
    // ORG_GRADLE_PROJECT_signingPassword). Local builds and the verify job build unsigned.
    extensions.configure<SigningExtension> {
        val signingKey = providers.gradleProperty("signingKey")
        if (signingKey.isPresent) {
            useInMemoryPgpKeys(signingKey.get(), providers.gradleProperty("signingPassword").orNull)
            sign(extensions.getByType<PublishingExtension>().publications["maven"])
        }
    }

    tasks.named("publishMavenPublicationToCentralStagingRepository") {
        dependsOn(cleanCentralStaging)
    }
}

// The Central Portal bundle: build/central/central-bundle.zip. Maven Central computes the
// maven-metadata.xml files itself, so they stay out.
val centralBundle by tasks.registering(Zip::class) {
    group = "publishing"
    description = "Builds the Maven Central bundle of the published modules."
    dependsOn(publishedModules.keys.map { ":$it:publishMavenPublicationToCentralStagingRepository" })
    from(centralStaging) {
        exclude("**/maven-metadata.xml*")
    }
    destinationDirectory.set(layout.buildDirectory.dir("central"))
    archiveFileName.set("central-bundle.zip")
}

// Apply the io.spring.dependency-management plugin to all subprojects via buildscript classpath.
buildscript {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
    dependencies {
        classpath("io.spring.gradle:dependency-management-plugin:${rootProject.properties["springDependencyManagementVersion"]}")
    }
}
