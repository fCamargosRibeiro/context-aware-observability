plugins {
    `java-library`
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

val springBootVersion = providers.gradleProperty("springBootVersion").get()
val archunitVersion = providers.gradleProperty("archunitVersion").get()

dependencies {
    // O core não tem dependências de runtime (RNF-01). O BOM do Boot só gerencia versões de teste.
    testImplementation(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.assertj:assertj-core")
    testImplementation("com.tngtech.archunit:archunit-junit6:$archunitVersion")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}
