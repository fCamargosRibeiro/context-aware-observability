package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Campos do body sem o filtro de correlação (seam 1): sem o escopo da requisição, que fecharia o do body (ADR-0010),
 * nada pode ficar no contexto da thread depois da requisição.
 */
@SpringBootTest(classes = ComponentTestApplication.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(ContextFieldsProbeConfiguration.class)
@TestPropertySource(properties = "context-aware.fields.end-to-end-id.policy=ALLOW")
class BodyFieldWithoutFilterComponentTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void givenNoCorrelationFilter_whenRequestWithBodyFieldEnds_thenTheThreadContextHasNoField() throws Exception {
        // when: o MockMvc atende na thread do teste
        MvcResult result = mvc.perform(post("/probe/body-fields").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"endToEndId": "E2E-1"}""")).andReturn();

        // then
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(ExecutionContext.current().fields()).isEmpty();
    }
}
