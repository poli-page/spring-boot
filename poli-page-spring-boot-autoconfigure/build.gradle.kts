plugins {
    `java-test-fixtures`
}

description = "Common auto-configuration for the Poli Page Spring Boot starter (MVC + WebFlux share this)"

dependencies {
    // Built from the sdk-java commit in sdk.pin (see the root build.gradle.kts).
    api("page.poli:sdk:0.33.0")
    api("org.springframework.boot:spring-boot-autoconfigure")
    // Bean Validation for PoliPageProperties. Not optional: without a provider, Spring Boot skips
    // the @Validated binding checks (the app starts with request-timeout=700s), and an app that
    // reads PoliPageProperties gets javac -Xlint:classfile warnings for the unresolved constraints.
    api("org.springframework.boot:spring-boot-starter-validation")

    // The error handler; both starters bring spring-web.
    compileOnly("org.springframework:spring-web")

    // Optional dependencies — beans are @ConditionalOnClass so consumers without these still get a working starter.
    compileOnly("org.springframework.boot:spring-boot-actuator")
    compileOnly("io.micrometer:micrometer-core")

    annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")
    compileOnly("org.springframework.boot:spring-boot-configuration-processor")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-actuator")
    testImplementation("io.micrometer:micrometer-core")
    testImplementation("org.springframework:spring-web")
    testImplementation("com.fasterxml.jackson.datatype:jackson-datatype-jdk8")

    // Shared with the example apps' tests: the test keys and the stubbed API.
    testFixturesApi("org.wiremock:wiremock-standalone:3.13.2")
    // The contract tests' runner (contract package) returns JUnit dynamic tests.
    testFixturesImplementation("org.junit.jupiter:junit-jupiter-api")
}
