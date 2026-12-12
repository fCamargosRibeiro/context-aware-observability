package io.github.fcamargosribeiro.observability;

import org.junit.jupiter.api.Test;
import org.springframework.boot.configurationmetadata.ConfigurationMetadataProperty;
import org.springframework.boot.configurationmetadata.ConfigurationMetadataRepositoryJsonBuilder;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.Map;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Metadata de configuração empacotada no JAR do starter, lida como a IDE a lê (CA-23 da SPEC-001, CA-14 da
 * SPEC-002). O caminho do JAR vem do
 * Gradle, que o gera antes desta suíte.
 */
class ConfigurationMetadataTest {

    private static final String METADATA = "META-INF/spring-configuration-metadata.json";

    // CA-23 da SPEC-001; CA-14 da SPEC-002; CA-20 da SPEC-003
    @Test
    void givenStarterJar_whenMetadataIsRead_thenThePropertiesMatchTheContract() throws Exception {
        // given
        String starterJar = System.getProperty("starter.jar");
        assertThat(starterJar)
                .as("system property starter.jar (set by the Gradle test task; run this test through Gradle)")
                .isNotBlank();
        Path jar = Path.of(starterJar);

        // when
        Map<String, ConfigurationMetadataProperty> properties = readMetadata(jar);

        // then
        assertThat(properties).containsOnlyKeys(
                "context-aware.enabled",
                "context-aware.correlation.header",
                "context-aware.correlation.mdc-key",
                "context-aware.correlation.return-in-response",
                "context-aware.correlation.trust-inbound",
                "context-aware.propagation.enabled",
                // CA-16 da SPEC-004
                "context-aware.propagation.field-destinations",
                // CA-20 da SPEC-003
                "context-aware.fields",
                "context-aware.security.hmac.key");
        assertProperty(properties.get("context-aware.enabled"), "java.lang.Boolean", true);
        assertProperty(properties.get("context-aware.correlation.header"), "java.lang.String", "X-Correlation-Id");
        assertProperty(properties.get("context-aware.correlation.mdc-key"), "java.lang.String", "correlationId");
        assertProperty(properties.get("context-aware.correlation.return-in-response"), "java.lang.Boolean", true);
        assertProperty(properties.get("context-aware.correlation.trust-inbound"), "java.lang.Boolean", false);
        assertProperty(properties.get("context-aware.propagation.enabled"), "java.lang.Boolean", true);
        assertProperty(properties.get("context-aware.fields"),
                "java.util.Map<java.lang.String,io.github.fcamargosribeiro.observability.autoconfigure.api.ContextAwareProperties$Field>",
                null);
        assertProperty(properties.get("context-aware.security.hmac.key"), "java.lang.String", null);
        assertProperty(properties.get("context-aware.propagation.field-destinations"),
                "java.util.List<java.lang.String>", null);
        assertThat(properties.get("context-aware.fields").getDescription()).contains("outbound-header");
    }

    private static void assertProperty(ConfigurationMetadataProperty property, String type, Object defaultValue) {
        assertThat(property.getType()).as("type of %s", property.getId()).isEqualTo(type);
        assertThat(property.getDefaultValue()).as("default of %s", property.getId()).isEqualTo(defaultValue);
        assertThat(property.getDescription()).as("description of %s", property.getId()).isNotBlank();
    }

    private static Map<String, ConfigurationMetadataProperty> readMetadata(Path jar) throws Exception {
        try (JarFile file = new JarFile(jar.toFile())) {
            ZipEntry entry = file.getEntry(METADATA);
            assertThat(entry).as("%s in %s", METADATA, jar.getFileName()).isNotNull();
            try (InputStream json = file.getInputStream(entry)) {
                return ConfigurationMetadataRepositoryJsonBuilder.create(json).build().getAllProperties();
            }
        }
    }
}
