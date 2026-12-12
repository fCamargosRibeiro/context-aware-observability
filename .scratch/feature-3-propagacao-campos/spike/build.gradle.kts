plugins { application }

repositories { mavenCentral() }

dependencies {
    implementation(platform("org.springframework.boot:spring-boot-dependencies:4.1.3"))
    implementation("org.springframework.boot:spring-boot-starter-restclient")
    // As quatro bibliotecas de cliente que o Boot 4.1.3 sabe usar, além do JDK e do HttpURLConnection.
    implementation("org.apache.httpcomponents.client5:httpclient5")
    implementation("org.eclipse.jetty:jetty-client")
    implementation("io.projectreactor.netty:reactor-netty-http")
}

java { toolchain.languageVersion.set(JavaLanguageVersion.of(25)) }
application { mainClass.set("redirectspike.RedirectSpike") }
