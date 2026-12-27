plugins {
    id("org.springframework.boot") version "4.2.0"
}

description = "Example WebFlux Spring Boot app mirroring the MVC sibling, returning Mono / Flux types"

dependencies {
    implementation(project(":poli-page-spring-boot-starter-webflux"))
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("io.micrometer:micrometer-registry-prometheus")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation(testFixtures(project(":poli-page-spring-boot-autoconfigure")))
}

// The classes the README and the docs embed (src/snippets): the tests compile them, so they keep
// up with the starter, and no jar holds them.
val sourceSets = the<SourceSetContainer>()
val snippets: SourceSet =
    sourceSets.create("snippets") {
        compileClasspath += sourceSets["main"].compileClasspath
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
    val contract = providers.environmentVariable("POLI_CONTRACT")
    inputs.property("contractSet", contract.map { it.isNotBlank() }.orElse(false))
    inputs
        .files(contract.map { listOf(it) }.orElse(listOf()))
        .withPropertyName("contract")
        .withPathSensitivity(PathSensitivity.NONE)
}

tasks.named<org.springframework.boot.gradle.tasks.bundling.BootJar>("bootJar") {
    archiveBaseName.set("poli-page-example-webflux")
    mainClass.set("page.poli.example.webflux.ExampleApplication")
}

tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootRun") {
    mainClass.set("page.poli.example.webflux.ExampleApplication")
}

tasks.named("javadocJar") { enabled = false }
tasks.named("sourcesJar") { enabled = false }
