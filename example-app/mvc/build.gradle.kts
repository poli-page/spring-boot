plugins {
    id("org.springframework.boot") version "4.2.0"
}

description = "Example MVC Spring Boot app demonstrating every Poli Page SDK method via the starter"

dependencies {
    implementation(project(":poli-page-spring-boot-starter"))
    // #region actuator
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    // #endregion actuator
    // #region prometheus
    implementation("io.micrometer:micrometer-registry-prometheus")
    // #endregion prometheus

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation(testFixtures(project(":poli-page-spring-boot-autoconfigure")))
}

// The classes the README and the docs embed (src/snippets): the tests compile them, so they keep
// up with the starter, and no jar holds them. The testing page's snippets are tests, so they compile
// against the test classpath; they are not run.
val sourceSets = the<SourceSetContainer>()
val snippets: SourceSet =
    sourceSets.create("snippets") {
        compileClasspath += sourceSets["test"].compileClasspath
    }

// For the @TransactionalEventListener of the observability page.
dependencies { "snippetsCompileOnly"("org.springframework:spring-tx") }

// @MockitoBean is new in Spring Boot 3.4: CI's 3.4 cells compile the test that uses it.
val springBootVersion = rootProject.properties["springBootVersion"] as String
if (springBootVersion.startsWith("3.2.") || springBootVersion.startsWith("3.3.")) {
    snippets.java.exclude("**/InvoiceControllerTest.java")
}

tasks.named("test") { dependsOn(snippets.compileJavaTaskName) }

// The Boot plugin imports the BOM of its own version (above); import the build's springBootVersion
// again after it, so the app follows CI's Spring Boot matrix like the starters do.
extensions.configure<io.spring.gradle.dependencymanagement.dsl.DependencyManagementExtension> {
    imports {
        mavenBom("org.springframework.boot:spring-boot-dependencies:${rootProject.properties["springBootVersion"]}")
    }
}

// The contract tests (ContractTest) read the file at POLI_CONTRACT, and fail without it. It is an
// input, so a cached result never stands in for a run against another contract.
tasks.named<Test>("test") {
    // ContractTest and DocsSnippetsTest also read these files of the repository.
    inputs
        .files(
            rootProject.fileTree(rootProject.projectDir) {
                include(
                    "README.md",
                    "CHANGELOG.md",
                    "docs/src/content/**",
                    "example-app/*/build.gradle.kts",
                    "example-app/*/src/**",
                    "poli-page-*/src/main/**",
                )
            },
        ).withPropertyName("documentation")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    val contract = providers.environmentVariable("POLI_CONTRACT")
    inputs.property("contractSet", contract.map { it.isNotBlank() }.orElse(false))
    inputs
        .files(contract.map { listOf(it) }.orElse(listOf()))
        .withPropertyName("contract")
        .withPathSensitivity(PathSensitivity.NONE)
}

tasks.named<org.springframework.boot.gradle.tasks.bundling.BootJar>("bootJar") {
    archiveBaseName.set("poli-page-example-mvc")
    mainClass.set("page.poli.example.mvc.ExampleApplication")
}

tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootRun") {
    mainClass.set("page.poli.example.mvc.ExampleApplication")
    // POLI_PAGE_API_KEY is read from the environment by default; uncomment to override:
    // environment("POLI_PAGE_API_KEY", "pp_sandbox_…")
}

// Example app is not published.
tasks.named("javadocJar") { enabled = false }
tasks.named("sourcesJar") { enabled = false }
