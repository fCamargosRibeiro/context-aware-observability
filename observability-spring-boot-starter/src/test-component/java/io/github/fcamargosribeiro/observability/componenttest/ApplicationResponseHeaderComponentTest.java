package io.github.fcamargosribeiro.observability.componenttest;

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
 * Header de correlação gravado pela própria aplicação (CA-11): o valor dela prevalece e o cliente recebe um único
 * header.
 */
@SpringBootTest(classes = ComponentTestApplication.class)
@AutoConfigureMockMvc
@TestPropertySource(properties = "context-aware.correlation.trust-inbound=true")
class ApplicationResponseHeaderComponentTest {

    @Autowired
    private MockMvc mvc;

    // CA-11
    @Test
    void givenControllerThatReplacesTheCorrelationHeader_whenRequestArrives_thenClientReceivesOnlyTheAppValue()
            throws Exception {
        // given
        var request = get("/probe/replace-header").header("X-Correlation-Id", "id-entrada");

        // when
        MvcResult result = mvc.perform(request).andReturn();

        // then
        assertThat(result.getResponse().getContentAsString()).isEqualTo("id-entrada");
        assertThat(result.getResponse().getHeaders("X-Correlation-Id")).containsExactly("app-value");
    }
}
