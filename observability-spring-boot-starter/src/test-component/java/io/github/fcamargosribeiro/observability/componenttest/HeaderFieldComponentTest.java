package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.ReceivedCall;
import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.RecordingReceiver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Campos de header da SPEC-003 (seam 1): o que os eventos de log e a leitura pela API do core mostram de um campo
 * declarado em {@code context-aware.fields.<nome>.header}.
 */
@SpringBootTest(classes = ComponentTestApplication.class)
@AutoConfigureMockMvc
@Import({ContextFieldsProbeConfiguration.class, OutboundReceiverConfiguration.class})
@TestPropertySource(properties = {
        "context-aware.fields.channel-id.header=X-Channel-Id",
        "context-aware.fields.channel-id.policy=ALLOW"
})
class HeaderFieldComponentTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RecordingReceiver receiver;

    @AfterEach
    void forgetReceivedCalls() {
        receiver.clear();
    }

    // CA-06: trust-inbound no padrão (false)
    @Test
    void givenAllowHeaderFieldAndUntrustedInbound_whenRequestCarriesTheHeader_thenEndpointEventHasTheField()
            throws Exception {
        // given
        try (CapturedLogs endpointLogs = CapturedLogs.of(ContextFieldsProbeController.LOG)) {

            // when
            mvc.perform(get("/probe/fields").header("X-Channel-Id", "mobile"));

            // then
            assertThat(endpointLogs.mdcValues("channel-id")).containsExactly("mobile");
        }
    }

    // CA-06: desde a primeira linha da requisição, antes da leitura do body
    @Test
    void givenAllowHeaderFieldAndUntrustedInbound_whenRequestCarriesTheHeader_thenBeforeBodyEventHasTheField()
            throws Exception {
        // given
        try (CapturedLogs beforeBodyLogs = CapturedLogs.of(ContextFieldsProbeConfiguration.BEFORE_BODY_LOG)) {

            // when
            mvc.perform(get("/probe/fields").header("X-Channel-Id", "mobile"));

            // then
            assertThat(beforeBodyLogs.mdcValues("channel-id")).containsExactly("mobile");
        }
    }

    // CA-06: a leitura pela API do core devolve o mesmo valor
    @Test
    void givenAllowHeaderFieldAndUntrustedInbound_whenRequestCarriesTheHeader_thenCoreApiReturnsTheValue()
            throws Exception {
        // given: o campo channel-id declarado com ALLOW

        // when
        String body = mvc.perform(get("/probe/fields").header("X-Channel-Id", "mobile"))
                .andReturn().getResponse().getContentAsString();

        // then
        assertThat(body).isEqualTo("{\"channel-id\":\"mobile\"}");
    }

    // CA-19 (header): o campo fica só no contexto e no MDC; nada sai na resposta nem na chamada de saída
    @Test
    void givenAllowHeaderField_whenEndpointCallsThroughAutoConfiguredBuilder_thenTheFieldValueLeavesNowhere()
            throws Exception {
        // given: um valor de campo único, para ser procurado em todos os headers
        String fieldValue = "canal-" + UUID.randomUUID();
        String callId = UUID.randomUUID().toString();

        try (CapturedLogs endpointLogs = CapturedLogs.of(OutboundCallController.LOG)) {

            // when
            MvcResult result = mvc.perform(get("/probe/outbound").param("call", callId)
                    .header("X-Channel-Id", fieldValue)).andReturn();

            // then: o campo foi extraído, e o destinatário recebe só o header de correlação, com o ID do log
            assertThat(endpointLogs.mdcValues("channel-id")).containsExactly(fieldValue);
            ReceivedCall call = assertThat(receiver.callsWith(callId)).singleElement().actual();
            assertThat(call.values("X-Correlation-Id")).containsExactlyElementsOf(endpointLogs.mdcValues("correlationId"));
            assertThat(call.headers()).doesNotContainKey("X-Channel-Id");
            assertThat(call.headers().values()).allSatisfy(values ->
                    assertThat(values).noneMatch(value -> value.contains(fieldValue)));
            var response = result.getResponse();
            assertThat(response.getHeaderNames()).allSatisfy(name ->
                    assertThat(response.getHeaders(name)).noneMatch(value -> value.contains(fieldValue)));
        }
    }
}
