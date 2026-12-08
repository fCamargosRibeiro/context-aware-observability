plugins {
    application
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

val springBootVersion = providers.gradleProperty("springBootVersion").get()

dependencies {
    implementation(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
    implementation(project(":observability-spring-boot-starter"))
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    // Tracing com o bridge OTel e sem exporter (ADR-0007): traceId nos logs, nada enviado para fora.
    implementation("io.micrometer:micrometer-tracing-bridge-otel")
    implementation("org.springframework.boot:spring-boot-micrometer-tracing-opentelemetry")
}

application {
    mainClass.set("io.github.fcamargosribeiro.samples.account.AccountServiceApplication")
}
