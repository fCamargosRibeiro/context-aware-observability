package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.context.api.ContextScope;
import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Campos do body quando a aplicação, depois do filtro de correlação, abre pela API do core um escopo com um contexto
 * vazio em volta do handler: o escopo da requisição continua aberto por fora, e os campos do body entram no contexto
 * (RF-08 da SPEC-003, achado 1 da segunda revisão do ticket 06).
 */
@SpringBootTest(classes = ComponentTestApplication.class)
@AutoConfigureMockMvc
@Import({ContextFieldsProbeConfiguration.class, BodyFieldUnderApplicationScopeComponentTest.EmptyScopeFilter.class})
@TestPropertySource(properties = "context-aware.fields.end-to-end-id.policy=ALLOW")
class BodyFieldUnderApplicationScopeComponentTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void givenApplicationScopeWithEmptyContextInsideTheRequestScope_whenBodyIsRead_thenBodyFieldEntersTheContext()
            throws Exception {
        // given
        try (CapturedLogs endpoint = CapturedLogs.of(ContextFieldsProbeController.LOG)) {

            // when
            var result = mvc.perform(post("/probe/body-fields").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"endToEndId": "E2E-1"}""")).andReturn();

            // then
            assertThat(result.getResponse().getContentAsString()).isEqualTo("{\"end-to-end-id\":\"E2E-1\"}");
            assertThat(endpoint.mdcValues("end-to-end-id")).containsExactly("E2E-1");
        }
    }

    /** Filtro da aplicação, logo depois do de correlação, que atende a requisição dentro de um contexto vazio. */
    @TestConfiguration(proxyBeanMethods = false)
    static class EmptyScopeFilter {

        @Bean
        FilterRegistrationBean<Filter> emptyScopeFilter() {
            var registration = new FilterRegistrationBean<Filter>((request, response, chain) -> {
                try (ContextScope scope = ExecutionContext.empty().open()) {
                    chain.doFilter(request, response);
                }
            });
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 3);
            return registration;
        }
    }
}
