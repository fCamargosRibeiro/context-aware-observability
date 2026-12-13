package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.ReceivedCall;
import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.RecordingReceiver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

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
        "context-aware.fields.channel-id.policy=ALLOW",
        "context-aware.fields.end-to-end-id.policy=HMAC",
        "context-aware.fields.end-to-end-id.outbound-header=X-End-To-End-Ref",
        // Chave fictícia de teste: Base64 de "0123456789abcdef0123456789abcdef".
        "context-aware.security.hmac.key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
})
class FieldPropagationComponentTest {

    private static final String LIBRARY_PACKAGE = "io.github.fcamargosribeiro.observability";

    /** Loggers da aplicação de teste, que ficam sob o pacote da biblioteca mas não são do starter. */
    private static final String TEST_APPLICATION_PACKAGE = LIBRARY_PACKAGE + ".componenttest";

    /** Código de referência de {@code E2E-REF-1}: {@code openssl dgst -sha256 -hmac} com a chave fictícia, 16 bytes. */
    private static final String END_TO_END_REFERENCE_CODE = "cc65ef6d519189c5b23ccc102e932e02";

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

        // CA-04: o campo de body HMAC e o de header ALLOW, depois da leitura do body
        @Test
        void givenHeaderAllowAndBodyHmacFieldsWithOutboundHeaders_whenEndpointCallsAfterReadingTheBody_thenEachArrivesOnce()
                throws Exception {
            // given
            String callId = UUID.randomUUID().toString();
            try (CapturedLogs endpointLogs = CapturedLogs.of(OutboundCallController.LOG);
                 CapturedLogs starterLogs = CapturedLogs.atDebug(LIBRARY_PACKAGE)) {

                // when
                mvc.perform(post("/probe/outbound/body").param("call", callId).with(csrf())
                        .header("X-Order-Id", "ORD-42").header("X-Channel-Id", "mobile")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"endToEndId": "E2E-REF-1"}"""));

                // then
                ReceivedCall call = assertThat(receiver.callsWith(callId)).singleElement().actual();
                assertThat(call.values("X-Order-Id")).containsExactly("ORD-42");
                assertThat(call.values("X-End-To-End-Ref")).containsExactly(END_TO_END_REFERENCE_CODE);
                assertThat(call.values("X-Correlation-Id"))
                        .containsExactlyElementsOf(endpointLogs.mdcValues("correlationId"));
                assertThat(call.headers().values()).allSatisfy(values -> assertThat(values)
                        .noneMatch(value -> value.contains("mobile") || value.contains("E2E-REF-1")));
                assertThat(starterLogs.eventsOutside(TEST_APPLICATION_PACKAGE)).isEmpty();
            }
        }

        // CA-06: o valor da aplicação prevalece, uma vez, mesmo com outra caixa no nome; sem ele, sai o do contexto
        @Test
        void givenApplicationSetsTheOutboundHeaderWithAnotherCase_whenItCallsTheReceiver_thenOnlyItsValueArrivesOnce()
                throws Exception {
            // given
            String callId = UUID.randomUUID().toString();

            // when: uma chamada com x-order-id=APP-7 e outra sem o header
            mvc.perform(get("/probe/outbound/explicit-header").param("call", callId)
                    .param("headerName", "x-order-id").param("value", "APP-7").header("X-Order-Id", "ORD-42"));

            // then
            assertThat(receiver.callsWith(callId)).extracting(call -> call.values("X-Order-Id"))
                    .containsExactly(List.of("APP-7"), List.of("ORD-42"));
        }

        // CA-06: fora da allowlist, o header da aplicação chega intacto
        @Test
        void givenApplicationSetsTheOutboundHeader_whenItCallsAnotherOrigin_thenItsValueArrivesIntact() throws Exception {
            // given
            String callId = UUID.randomUUID().toString();

            // when
            mvc.perform(get("/probe/outbound/other-origin/explicit-header").param("call", callId)
                    .param("headerName", "x-order-id").param("value", "APP-7").header("X-Order-Id", "ORD-42"));

            // then
            ReceivedCall call = assertThat(receiver.callsWith(callId)).singleElement().actual();
            assertThat(call.values("X-Order-Id")).containsExactly("APP-7");
        }

        // CA-07: um campo ausente no contexto (header não enviado ou valor recusado) não gera header de saída
        @ParameterizedTest(name = "{0}")
        @MethodSource("io.github.fcamargosribeiro.observability.componenttest.FieldPropagationComponentTest#absentOrderIds")
        void givenOutboundFieldAbsentFromContext_whenEndpointCallsTheReceiver_thenNoOutboundHeaderAndTheCallCompletes(
                String description, Optional<String> orderId) throws Exception {
            // given
            String callId = UUID.randomUUID().toString();
            var request = get("/probe/outbound").param("call", callId);
            orderId.ifPresent(value -> request.header("X-Order-Id", value));

            // when
            MvcResult result = mvc.perform(request).andReturn();

            // then
            assertThat(result.getResponse().getStatus()).isEqualTo(200);
            ReceivedCall call = assertThat(receiver.callsWith(callId)).singleElement().actual();
            assertThat(call.values("X-Order-Id")).isEmpty();
            assertThat(call.values("X-Correlation-Id")).hasSize(1);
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

    /** Header não enviado e valor recusado pela validação do ALLOW (129 caracteres). */
    static Stream<Arguments> absentOrderIds() {
        return Stream.of(
                Arguments.of("header não enviado", Optional.empty()),
                Arguments.of("valor inválido", Optional.of("A".repeat(129))));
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
