package io.github.fcamargosribeiro.observability.componenttest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Sobreposição da política de um campo por variável de ambiente (CA-18 da SPEC-003, seam 1). O campo é declarado
 * numa fonte com a precedência de um arquivo de configuração, e a variável vem de uma
 * {@link SystemEnvironmentPropertySource} acima dela, como no ambiente real. Um {@code @TestPropertySource} ficaria
 * acima da variável e não serviria.
 */
@SpringBootTest(classes = ComponentTestApplication.class)
@AutoConfigureMockMvc
@Import(ContextFieldsProbeConfiguration.class)
@ContextConfiguration(initializers = HeaderFieldEnvironmentOverrideComponentTest.FileAndEnvironment.class)
class HeaderFieldEnvironmentOverrideComponentTest {

    @Autowired
    private MockMvc mvc;

    // CA-18: a variável sobrepõe a política do campo do arquivo, sem criar outro campo
    @Test
    void givenAllowFieldInFileAndDropInEnvironment_whenRequestCarriesTheValue_thenFieldAppearsInNoEventAndNoOtherFieldIsCreated()
            throws Exception {
        // given: end-to-end-id ALLOW no arquivo, DROP no ambiente; channel-id ALLOW, sem sobreposição
        var request = get("/probe/fields").header("X-End-To-End-Id", "E2E-1").header("X-Channel-Id", "mobile");

        try (CapturedLogs beforeBodyLogs = CapturedLogs.of(ContextFieldsProbeConfiguration.BEFORE_BODY_LOG);
             CapturedLogs endpointLogs = CapturedLogs.of(ContextFieldsProbeController.LOG)) {

            // when
            String fields = mvc.perform(request).andReturn().getResponse().getContentAsString();

            // then: o campo sem sobreposição foi extraído, e o sobreposto não aparece em nenhum evento
            assertThat(fields).isEqualTo("{\"channel-id\":\"mobile\"}");
            assertThat(endpointLogs.mdcValues("channel-id")).containsExactly("mobile");
            assertThat(beforeBodyLogs.events()).isNotEmpty();
            assertThat(endpointLogs.events()).isNotEmpty();
            assertThat(beforeBodyLogs.events()).allSatisfy(event ->
                    assertThat(event.getMDCPropertyMap()).doesNotContainKey("end-to-end-id"));
            assertThat(endpointLogs.events()).allSatisfy(event ->
                    assertThat(event.getMDCPropertyMap()).doesNotContainKey("end-to-end-id"));
        }
    }

    /** O arquivo de configuração e o ambiente, na ordem de precedência real: o ambiente acima do arquivo. */
    static final class FileAndEnvironment implements ApplicationContextInitializer<ConfigurableApplicationContext> {

        private static final String FILE = "test-application-properties";

        @Override
        public void initialize(ConfigurableApplicationContext context) {
            MutablePropertySources sources = context.getEnvironment().getPropertySources();
            sources.addLast(new MapPropertySource(FILE, Map.of(
                    "context-aware.fields.end-to-end-id.header", "X-End-To-End-Id",
                    "context-aware.fields.end-to-end-id.policy", "ALLOW",
                    "context-aware.fields.channel-id.header", "X-Channel-Id",
                    "context-aware.fields.channel-id.policy", "ALLOW")));
            sources.addBefore(FILE, new SystemEnvironmentPropertySource("test-environment", Map.of(
                    "CONTEXT_AWARE_FIELDS_END_TO_END_ID_POLICY", "DROP")));
        }
    }
}
