package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.ReceivedCall;
import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.RecordingReceiver;
import org.junit.jupiter.api.AfterEach;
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
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * {@code DROP} por variável de ambiente sobre um campo com {@code outbound-header} no arquivo (CA-07 da SPEC-004,
 * seam 1). A variável vem de uma {@link SystemEnvironmentPropertySource} acima do arquivo, como no ambiente real e no
 * CA-18 da SPEC-003; um {@code @TestPropertySource} ficaria acima da variável e não serviria.
 */
@SpringBootTest(classes = ComponentTestApplication.class)
@AutoConfigureMockMvc
@Import({OutboundReceiverConfiguration.class, ReceiverInFieldDestinationsConfiguration.class})
@ContextConfiguration(initializers = FieldPropagationEnvironmentOverrideComponentTest.FileAndEnvironment.class)
class FieldPropagationEnvironmentOverrideComponentTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RecordingReceiver receiver;

    @AfterEach
    void forgetReceivedCalls() {
        receiver.clear();
    }

    // CA-07: a aplicação iniciou, e o campo DROP não gera header de saída
    @Test
    void givenOutboundFieldDroppedByEnvironment_whenEndpointCallsTheReceiver_thenNoOutboundHeaderAndTheCallCompletes()
            throws Exception {
        // given: order-id ALLOW com outbound-header no arquivo, DROP no ambiente, e o destinatário na allowlist
        String callId = UUID.randomUUID().toString();

        // when
        MvcResult result = mvc.perform(get("/probe/outbound").param("call", callId).header("X-Order-Id", "ORD-42"))
                .andReturn();

        // then
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        ReceivedCall call = assertThat(receiver.callsWith(callId)).singleElement().actual();
        assertThat(call.values("X-Order-Id")).isEmpty();
        assertThat(call.values("X-Correlation-Id")).hasSize(1);
        assertThat(call.headers().values()).allSatisfy(values ->
                assertThat(values).noneMatch(value -> value.contains("ORD-42")));
    }

    /** O arquivo de configuração e o ambiente, na ordem de precedência real: o ambiente acima do arquivo. */
    static final class FileAndEnvironment implements ApplicationContextInitializer<ConfigurableApplicationContext> {

        private static final String FILE = "test-application-properties";

        @Override
        public void initialize(ConfigurableApplicationContext context) {
            MutablePropertySources sources = context.getEnvironment().getPropertySources();
            sources.addLast(new MapPropertySource(FILE, Map.of(
                    "context-aware.fields.order-id.header", "X-Order-Id",
                    "context-aware.fields.order-id.policy", "ALLOW",
                    "context-aware.fields.order-id.outbound-header", "X-Order-Id",
                    "probe.receiver-in-field-destinations", "true")));
            sources.addBefore(FILE, new SystemEnvironmentPropertySource("test-environment", Map.of(
                    "CONTEXT_AWARE_FIELDS_ORDER_ID_POLICY", "DROP")));
        }
    }
}
