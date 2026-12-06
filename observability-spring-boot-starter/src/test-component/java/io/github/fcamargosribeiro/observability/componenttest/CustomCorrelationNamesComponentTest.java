package io.github.fcamargosribeiro.observability.componenttest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Nomes customizados do header e da chave do MDC (CA-12).
 */
@SpringBootTest(classes = ComponentTestApplication.class)
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "context-aware.correlation.trust-inbound=true",
        "context-aware.correlation.header=X-Trace-Ref",
        "context-aware.correlation.mdc-key=correlation_id"})
class CustomCorrelationNamesComponentTest {

    @Autowired
    private MockMvc mvc;

    private CapturedLogs endpointLogs;

    @BeforeEach
    void captureLogs() {
        endpointLogs = CapturedLogs.of(ProbeController.LOG);
    }

    @AfterEach
    void releaseLogs() {
        endpointLogs.close();
    }

    // CA-12
    @Test
    void givenCustomHeaderAndMdcKey_whenRequestCarriesBothHeaders_thenOnlyTheCustomNamesAreUsed() throws Exception {
        // given
        var request = get("/probe")
                .header("X-Trace-Ref", "ref-123")
                .header("X-Correlation-Id", "default-header-id");

        // when
        MvcResult result = mvc.perform(request).andReturn();

        // then
        assertThat(result.getResponse().getHeaders("X-Trace-Ref")).containsExactly("ref-123");
        assertThat(result.getResponse().getHeaders("X-Correlation-Id")).isEmpty();
        assertThat(result.getResponse().getContentAsString()).isEqualTo("ref-123");
        assertThat(endpointLogs.mdcValues("correlation_id")).containsExactly("ref-123");
        assertThat(endpointLogs.mdcValues("correlationId")).containsExactly((String) null);
    }
}
