package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.ReceivedCall;
import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.RecordingReceiver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Propagação de saída do Correlation ID pelo {@code RestClient} do builder auto-configurado (SPEC-002, seam 1):
 * o que o destinatário HTTP local recebe na rede, comparado com os eventos de log do endpoint e com a resposta.
 */
@SpringBootTest(classes = ComponentTestApplication.class)
@AutoConfigureMockMvc
@Import(OutboundReceiverConfiguration.class)
class RestClientPropagationComponentTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RecordingReceiver receiver;

    private CapturedLogs endpointLogs;

    @BeforeEach
    void captureLogs() {
        endpointLogs = CapturedLogs.of(OutboundCallController.LOG);
    }

    @AfterEach
    void releaseLogsAndReceivedCalls() {
        endpointLogs.close();
        receiver.clear();
    }

    // CA-01
    @Test
    void givenDefaultConfigurationAndForgedInboundId_whenEndpointCallsThroughAutoConfiguredBuilder_thenReceiverGetsExactlyTheLoggedId()
            throws Exception {
        // given: confiança desligada (padrão) e um ID recebido que a política descarta
        String callId = UUID.randomUUID().toString();

        // when
        MvcResult result = mvc.perform(get("/probe/outbound").param("call", callId)
                .header("X-Correlation-Id", "forjado")).andReturn();

        // then
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        String loggedId = assertThat(endpointLogs.mdcValues("correlationId")).singleElement().isNotNull().actual();
        assertThat(result.getResponse().getHeader("X-Correlation-Id")).isEqualTo(loggedId);
        ReceivedCall call = assertThat(receiver.callsWith(callId)).singleElement().actual();
        assertThat(call.values("X-Correlation-Id")).containsExactly(loggedId);
        assertThat(loggedId).isNotEqualTo("forjado");
    }
}
