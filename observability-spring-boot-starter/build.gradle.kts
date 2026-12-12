plugins {
    `java-library`
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

val springBootVersion = providers.gradleProperty("springBootVersion").get()
val archunitVersion = providers.gradleProperty("archunitVersion").get()

dependencies {
    api(project(":observability-core"))

    implementation(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    implementation("org.slf4j:slf4j-api")

    // Gera META-INF/spring-configuration-metadata.json para a IDE (RNF-07).
    annotationProcessor(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
    annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")

    // Web MVC e Servlet vêm da aplicação; o starter só os usa quando presentes.
    compileOnly(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
    compileOnly("org.springframework:spring-webmvc")
    compileOnly("jakarta.servlet:jakarta.servlet-api")
    // RestClientCustomizer: o cliente HTTP vem da aplicação; sem ele, a propagação não é registrada (SPEC-002, RF-01).
    compileOnly("org.springframework.boot:spring-boot-restclient")

    // Suíte unitária, sem contexto Spring: arquitetura (CA-21) e metadata empacotada no JAR (CA-23).
    testImplementation(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.assertj:assertj-core")
    testImplementation("com.tngtech.archunit:archunit-junit6:$archunitVersion")
    // Leitor da metadata usado pelas ferramentas do Spring Boot; só para o teste do CA-23.
    testImplementation("org.springframework.boot:spring-boot-configuration-metadata")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

testing {
    suites {
        named<JvmTestSuite>("test") {
            useJUnitJupiter()
        }
        register<JvmTestSuite>("testComponent") {
            useJUnitJupiter()
            sources {
                java.setSrcDirs(listOf("src/test-component/java"))
                resources.setSrcDirs(listOf("src/test-component/resources"))
            }
            dependencies {
                implementation(project())
                implementation(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
                implementation("org.springframework.boot:spring-boot-starter-webmvc")
                implementation("org.springframework.boot:spring-boot-starter-webmvc-test")
                // CA-09: cadeia real do Spring Security na aplicação de teste.
                implementation("org.springframework.boot:spring-boot-starter-security")
                // SPEC-003: o token CSRF dos POST de teste (csrf()), sem afrouxar a cadeia da suíte.
                implementation("org.springframework.boot:spring-boot-starter-security-test")
                // CA-16: Micrometer Tracing com o bridge OTel e a observação HTTP do Boot (spec, Further Notes).
                implementation("io.micrometer:micrometer-tracing-bridge-otel")
                implementation("org.springframework.boot:spring-boot-micrometer-tracing-opentelemetry")
                // SPEC-002: o RestClient.Builder auto-configurado, que o starter customiza para a propagação de saída.
                implementation("org.springframework.boot:spring-boot-starter-restclient")
                implementation("org.assertj:assertj-core")
            }
        }
    }
}

// CA-23: o teste lê a metadata do JAR gerado, não das classes compiladas.
// O caminho absoluto fica fora da chave de cache: só o conteúdo do JAR é entrada do teste.
abstract class StarterJarArgument : CommandLineArgumentProvider {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val jar: RegularFileProperty

    override fun asArguments() = listOf("-Dstarter.jar=${jar.get().asFile.absolutePath}")
}

// O spring-boot-configuration-processor é "aggregating": numa compilação incremental, o Gradle entrega a ele as
// classes inalteradas já compiladas, sem Javadoc, e a metadata sai sem as descrições (ticket 12 da feature 2).
// O starter é pequeno, então compila sempre por inteiro.
tasks.named<JavaCompile>("compileJava") {
    options.isIncremental = false
}

tasks.named<Test>("test") {
    val argument = objects.newInstance<StarterJarArgument>()
    argument.jar.set(tasks.named<Jar>("jar").flatMap { it.archiveFile })
    jvmArgumentProviders.add(argument)
}

tasks.named("check") {
    dependsOn(testing.suites.named("testComponent"))
}
