plugins { application }

repositories { mavenCentral() }

dependencies {
    implementation(platform("org.springframework.boot:spring-boot-dependencies:4.1.3"))
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-restclient")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-micrometer-tracing-opentelemetry")
    implementation("io.micrometer:micrometer-tracing-bridge-otel")
    implementation("io.opentelemetry:opentelemetry-sdk")
}

java { toolchain.languageVersion.set(JavaLanguageVersion.of(25)) }
application { mainClass.set("spike.BaggageSpike") }

tasks.register<JavaExec>("interceptorSpike") {
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("interceptorspike.InterceptorSpike")
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
}
