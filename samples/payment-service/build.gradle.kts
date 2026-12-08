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
    // RestClient.Builder auto-configurado, que o starter customiza para propagar o Correlation ID (SPEC-002).
    implementation("org.springframework.boot:spring-boot-starter-restclient")
    // Tracing com o bridge OTel e sem exporter (ADR-0007): traceId nos logs, nada enviado para fora.
    implementation("io.micrometer:micrometer-tracing-bridge-otel")
    implementation("org.springframework.boot:spring-boot-micrometer-tracing-opentelemetry")
}

application {
    mainClass.set("io.github.fcamargosribeiro.samples.payment.PaymentServiceApplication")
}

testing {
    suites {
        named<JvmTestSuite>("test") {
            useJUnitJupiter()
        }
        // CA-24: a aplicação de exemplo inteira, com a chamada do README e a linha formatada do log.
        register<JvmTestSuite>("testComponent") {
            useJUnitJupiter()
            sources {
                java.setSrcDirs(listOf("src/test-component/java"))
                resources.setSrcDirs(listOf("src/test-component/resources"))
            }
            dependencies {
                implementation(project())
                // CA-16 da SPEC-002: o account-service sobe na mesma JVM, numa porta efêmera.
                implementation(project(":samples:account-service"))
                implementation(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
                implementation("org.springframework.boot:spring-boot-starter-webmvc-test")
                implementation("org.assertj:assertj-core")
            }
        }
    }
}

tasks.named("check") {
    dependsOn(testing.suites.named("testComponent"))
}
