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

    // Web MVC e Servlet vêm da aplicação; o starter só os usa quando presentes.
    compileOnly(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
    compileOnly("org.springframework:spring-webmvc")
    compileOnly("jakarta.servlet:jakarta.servlet-api")

    // Suíte unitária: só o teste de arquitetura (CA-21), sem Spring.
    testImplementation(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("com.tngtech.archunit:archunit-junit6:$archunitVersion")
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
                implementation("org.assertj:assertj-core")
            }
        }
    }
}

tasks.named("check") {
    dependsOn(testing.suites.named("testComponent"))
}
