package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.ReceivedCall;
import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.RecordingReceiver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Propagação de saída dos campos de contexto (SPEC-004, seam 1): o que o destinatário HTTP local recebe quando um campo
 * declara {@code outbound-header}, com o destinatário dentro ou fora da allowlist de destinos.
 */
@SpringBootTest(classes = ComponentTestApplication.class)
@AutoConfigureMockMvc
@Import({OutboundReceiverConfiguration.class, ReceiverInFieldDestinationsConfiguration.class})
@TestPropertySource(properties = {
        "context-aware.fields.order-id.header=X-Order-Id",
        "context-aware.fields.order-id.policy=ALLOW",
        "context-aware.fields.order-id.outbound-header=X-Order-Id",
        "context-aware.fields.channel-id.header=X-Channel-Id",
        "context-aware.fields.channel-id.policy=ALLOW"
})
class FieldPropagationComponentTest {

    private static final String LIBRARY_PACKAGE = "io.github.fcamargosribeiro.observability";

    /** Loggers da aplicação de teste, que ficam sob o pacote da biblioteca mas não são do starter. */
    private static final String TEST_APPLICATION_PACKAGE = LIBRARY_PACKAGE + ".componenttest";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RecordingReceiver receiver;

    @AfterEach
    void forgetReceivedCalls() {
        receiver.clear();
    }

    @Nested
    @TestPropertySource(properties = "probe.receiver-in-field-destinations=true")
    class ReceiverInTheAllowlist {

        // CA-04 (header)
        @Test
        void givenAllowHeaderFieldWithOutboundHeader_whenEndpointCallsTheReceiver_thenItGetsTheReceivedValueOnce()
                throws Exception {
            // given
            String callId = UUID.randomUUID().toString();
            try (CapturedLogs endpointLogs = CapturedLogs.of(OutboundCallController.LOG);
                 CapturedLogs starterLogs = CapturedLogs.atDebug(LIBRARY_PACKAGE)) {

                // when
                mvc.perform(get("/probe/outbound").param("call", callId)
                        .header("X-Order-Id", "ORD-42").header("X-Channel-Id", "mobile"));

                // then
                ReceivedCall call = assertThat(receiver.callsWith(callId)).singleElement().actual();
                assertThat(call.values("X-Order-Id")).containsExactly("ORD-42");
                assertThat(call.values("X-Correlation-Id"))
                        .containsExactlyElementsOf(endpointLogs.mdcValues("correlationId"));
                assertThat(call.headers().values()).allSatisfy(values ->
                        assertThat(values).noneMatch(value -> value.contains("mobile")));
                assertThat(starterLogs.eventsOutside(TEST_APPLICATION_PACKAGE)).isEmpty();
            }
        }

        // CA-05: outra origem (localhost em vez do IP) recebe o Correlation ID e nenhum header de saída
        @Test
        void givenAllowHeaderFieldWithOutboundHeader_whenEndpointCallsAnotherOrigin_thenOnlyTheCorrelationHeaderArrives()
                throws Exception {
            // given
            String callId = UUID.randomUUID().toString();
            try (CapturedLogs endpointLogs = CapturedLogs.of(OutboundCallController.LOG)) {

                // when
                mvc.perform(get("/probe/outbound/other-origin").param("call", callId)
                        .header("X-Order-Id", "ORD-42").header("X-Channel-Id", "mobile"));

                // then
                ReceivedCall call = assertThat(receiver.callsWith(callId)).singleElement().actual();
                assertThat(call.values("X-Correlation-Id"))
                        .containsExactlyElementsOf(endpointLogs.mdcValues("correlationId"));
                assertThat(call.values("X-Order-Id")).isEmpty();
                assertThat(call.headers().values()).allSatisfy(values ->
                        assertThat(values).noneMatch(value -> value.contains("ORD-42") || value.contains("mobile")));
            }
        }
    }

    @Nested
    class EmptyAllowlist {

        // CA-05: com a allowlist vazia (padrão), nem o destinatário recebe headers de saída
        @Test
        void givenAllowHeaderFieldWithOutboundHeader_whenEndpointCallsTheReceiver_thenOnlyTheCorrelationHeaderArrives()
                throws Exception {
            // given
            String callId = UUID.randomUUID().toString();
            try (CapturedLogs endpointLogs = CapturedLogs.of(OutboundCallController.LOG)) {

                // when
                mvc.perform(get("/probe/outbound").param("call", callId)
                        .header("X-Order-Id", "ORD-42").header("X-Channel-Id", "mobile"));

                // then
                ReceivedCall call = assertThat(receiver.callsWith(callId)).singleElement().actual();
                assertThat(call.values("X-Correlation-Id"))
                        .containsExactlyElementsOf(endpointLogs.mdcValues("correlationId"));
                assertThat(call.values("X-Order-Id")).isEmpty();
                assertThat(call.headers().values()).allSatisfy(values ->
                        assertThat(values).noneMatch(value -> value.contains("ORD-42") || value.contains("mobile")));
            }
        }
    }
}
