package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.ReceivedCall;
import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.RecordingReceiver;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Campos do body da SPEC-003 (seam 1): o que os eventos de log e a leitura pela API do core mostram dos componentes
 * anotados com {@code @ContextField} de um {@code @RequestBody} record.
 */
@SpringBootTest(classes = ComponentTestApplication.class)
@AutoConfigureMockMvc
@Import({ContextFieldsProbeConfiguration.class, OutboundReceiverConfiguration.class})
@TestPropertySource(properties = {
        "context-aware.fields.end-to-end-id.policy=ALLOW",
        "context-aware.fields.pix-key.policy=MASK",
        "context-aware.fields.payer-document.policy=HMAC",
        "context-aware.fields.amount.policy=ALLOW",
        "context-aware.fields.channel-doc.header=X-Channel-Doc",
        "context-aware.fields.channel-doc.policy=HMAC",
        "context-aware.fields.legacy-id.policy=DROP",
        "context-aware.fields.legacy-channel.header=X-Legacy-Channel",
        "context-aware.fields.legacy-channel.policy=DROP",
        // Chave fictícia de teste: o Base64 de "0123456789abcdef0123456789abcdef", 32 bytes.
        "context-aware.security.hmac.key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
})
class BodyFieldComponentTest {

    /** Códigos de referência calculados com {@code openssl dgst -sha256 -hmac} e a chave fictícia (ticket 01). */
    private static final String PAYER_DOCUMENT_CODE = "09a2fc99613b0664f447bf48aeb37f33";
    private static final String CHANNEL_DOC_CODE = "1914910051e67956b4e3f396c73b15cc";

    private static final String STARTER_LOGGERS = "io.github.fcamargosribeiro.observability";
    private static final String TEST_LOGGERS = BodyFieldComponentTest.class.getPackageName() + ".";
    private static final String FORGED_MARKER = "FORJADO";

    private static final String BODY = """
            {"endToEndId": "E2E-1", "pixKey": "0b3c2f9e-6d1a-4c8e-9f2b-7a5d4e3c2b1a",
             "payerDocument": "12345678901", "amount": "10.50"}""";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RecordingReceiver receiver;

    @AfterEach
    void forgetCalls() {
        receiver.clear();
    }

    // CA-07
    @Test
    void givenBodyAndHeaderFields_whenRequestArrives_thenEventsShowOnlyProtectedValuesAndBodyFieldsAfterTheBody()
            throws Exception {
        // given
        try (CapturedLogs beforeBody = CapturedLogs.of(ContextFieldsProbeConfiguration.BEFORE_BODY_LOG);
             CapturedLogs endpoint = CapturedLogs.of(ContextFieldsProbeController.LOG)) {

            // when
            mvc.perform(post("/probe/body-fields").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(BODY)
                    .header("X-Channel-Doc", "a b@c.com"));

            // then: antes do body, só o campo de header, já como código
            assertThat(mdc(beforeBody.events())).containsExactly(Map.of("channel-doc", CHANNEL_DOC_CODE));
            // no endpoint, os campos do body protegidos, o de header mantido e nada do componente sem anotação
            assertThat(mdc(endpoint.events())).containsExactly(Map.of(
                    "channel-doc", CHANNEL_DOC_CODE,
                    "end-to-end-id", "E2E-1",
                    "pix-key", "***2b1a",
                    "payer-document", PAYER_DOCUMENT_CODE));
            // nenhum evento traz o valor original de MASK ou HMAC
            assertThat(allMdcValues(beforeBody, endpoint)).noneMatch(value ->
                    value.contains("0b3c2f9e") || value.contains("12345678901") || value.contains("a b@c.com"));
        }
    }

    // CA-08 (body): campos inválidos são omitidos, com exatamente um DEBUG cada, sem o valor; null não gera evento
    @Test
    void givenInvalidBodyFieldsAndANullOne_whenRequestArrives_thenEachInvalidOneIsOmittedWithSingleDebugWithoutTheValue()
            throws Exception {
        // given: 129 caracteres no ALLOW, CR/LF no MASK e o HMAC null
        String tooLong = FORGED_MARKER + "x".repeat(129 - FORGED_MARKER.length());
        String body = """
                {"endToEndId": "%s", "pixKey": "%s\\r\\n1", "payerDocument": null}""".formatted(tooLong, FORGED_MARKER);

        // when
        MvcResult result;
        List<ILoggingEvent> starterEvents;
        try (CapturedLogs captured = CapturedLogs.atDebug(STARTER_LOGGERS)) {
            result = mvc.perform(post("/probe/body-fields").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content(body)).andReturn();
            starterEvents = captured.eventsOutside(TEST_LOGGERS);
        }

        // then: a requisição segue normalmente, sem os campos
        var response = result.getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{}");
        String correlationId = response.getHeader("X-Correlation-Id");
        assertThat(starterEvents).hasSize(2).allSatisfy(diagnostic -> {
            assertThat(diagnostic.getLevel()).isEqualTo(Level.DEBUG);
            assertThat(diagnostic.getFormattedMessage()).doesNotContain(FORGED_MARKER);
            assertThat(diagnostic.getMDCPropertyMap()).containsEntry("correlationId", correlationId);
            assertThat(diagnostic.getMDCPropertyMap().values()).noneMatch(value -> value.contains(FORGED_MARKER));
        });
        assertThat(starterEvents).extracting(ILoggingEvent::getFormattedMessage).satisfiesExactlyInAnyOrder(
                message -> assertThat(message).contains("end-to-end-id").contains("TOO_LONG"),
                message -> assertThat(message).contains("pix-key").contains("CONTROL_CHARACTER"));
    }

    // CA-09: componentes que não entram no contexto geram exatamente um DEBUG por situação, sem valor
    @Test
    void givenComponentsThatCannotBeRead_whenRequestArrives_thenEachSituationGetsSingleDebugAndRequestEndsNormally()
            throws Exception {
        // given
        String body = """
                {"channel": "%1$s-1", "notDeclared": "%1$s-2", "first": "%1$s-3", "second": "%1$s-4",
                 "amount": 7777.77}""".formatted(FORGED_MARKER);

        // when
        MvcResult result;
        List<ILoggingEvent> starterEvents;
        try (CapturedLogs captured = CapturedLogs.atDebug(STARTER_LOGGERS)) {
            result = mvc.perform(post("/probe/body-issues").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content(body)).andReturn();
            starterEvents = captured.eventsOutside(TEST_LOGGERS);
        }

        // then: a requisição termina normalmente, sem nenhum desses campos
        var response = result.getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{}");
        String correlationId = response.getHeader("X-Correlation-Id");
        assertThat(starterEvents).allSatisfy(diagnostic -> {
            assertThat(diagnostic.getLevel()).isEqualTo(Level.DEBUG);
            assertThat(diagnostic.getFormattedMessage()).doesNotContain(FORGED_MARKER, "7777");
            assertThat(diagnostic.getMDCPropertyMap()).containsEntry("correlationId", correlationId);
        });
        assertThat(starterEvents).extracting(ILoggingEvent::getFormattedMessage).satisfiesExactlyInAnyOrder(
                message -> assertThat(message).contains("channel").contains("HEADER_FIELD"),
                message -> assertThat(message).contains("notDeclared").contains("UNDECLARED"),
                message -> assertThat(message).contains("first, second").contains("DUPLICATE_NAME"),
                message -> assertThat(message).contains("amount").contains("UNSUPPORTED_TYPE"));
    }

    // RF-04 e RF-09: componentes de campos DROP, de body ou de header, não geram diagnóstico, mesmo com tipo não
    // aceito ou nome repetido
    @Test
    void givenComponentsOfDropFields_whenRequestArrives_thenNoDiagnosticIsLoggedAndTheOtherFieldsAreRead()
            throws Exception {
        // given
        String body = """
                {"legacyAmount": 7777.77, "legacyCode": "%1$s-1", "legacyChannel": "%1$s-2", "endToEndId": "E2E-1"}"""
                .formatted(FORGED_MARKER);

        // when
        MvcResult result;
        List<ILoggingEvent> starterEvents;
        try (CapturedLogs captured = CapturedLogs.atDebug(STARTER_LOGGERS)) {
            result = mvc.perform(post("/probe/body-dropped").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content(body)).andReturn();
            starterEvents = captured.eventsOutside(TEST_LOGGERS);
        }

        // then
        var response = result.getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{\"end-to-end-id\":\"E2E-1\"}");
        assertThat(starterEvents).extracting(ILoggingEvent::getFormattedMessage).isEmpty();
    }

    // RF-09: um acessor que lança exceção não falha a requisição; o componente gera um DEBUG, sem o valor
    @Test
    void givenComponentWhoseAccessorThrows_whenRequestArrives_thenItGetsSingleDebugAndRequestEndsNormally()
            throws Exception {
        // given
        String body = """
                {"endToEndId": "%s-1", "pixKey": "0b3c2f9e-6d1a-4c8e-9f2b-7a5d4e3c2b1a"}""".formatted(FORGED_MARKER);

        // when
        MvcResult result;
        List<ILoggingEvent> starterEvents;
        try (CapturedLogs captured = CapturedLogs.atDebug(STARTER_LOGGERS)) {
            result = mvc.perform(post("/probe/body-unreadable").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content(body)).andReturn();
            starterEvents = captured.eventsOutside(TEST_LOGGERS);
        }

        // then: a requisição segue com o outro campo
        var response = result.getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{\"pix-key\":\"***2b1a\"}");
        ILoggingEvent diagnostic = assertThat(starterEvents).singleElement().actual();
        assertThat(diagnostic.getLevel()).isEqualTo(Level.DEBUG);
        assertThat(diagnostic.getFormattedMessage()).contains("endToEndId").contains("UNREADABLE")
                .doesNotContain(FORGED_MARKER);
        assertThat(diagnostic.getThrowableProxy()).isNull();
    }

    // CA-19 (body): o campo fica só no contexto e no MDC; nada sai na resposta nem na chamada de saída
    @Test
    void givenBodyField_whenEndpointCallsThroughAutoConfiguredBuilder_thenTheFieldValueLeavesNowhere() throws Exception {
        // given: um valor de campo único, para ser procurado em todos os headers
        String fieldValue = "E2E-" + UUID.randomUUID();
        String callId = UUID.randomUUID().toString();

        try (CapturedLogs endpointLogs = CapturedLogs.of(OutboundCallController.LOG)) {

            // when
            MvcResult result = mvc.perform(post("/probe/outbound/body").param("call", callId).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content("""
                            {"endToEndId": "%s"}""".formatted(fieldValue))).andReturn();

            // then: o campo foi extraído, e o destinatário recebe só o header de correlação, com o ID do log
            assertThat(endpointLogs.mdcValues("end-to-end-id")).containsExactly(fieldValue);
            ReceivedCall call = assertThat(receiver.callsWith(callId)).singleElement().actual();
            assertThat(call.values("X-Correlation-Id"))
                    .containsExactlyElementsOf(endpointLogs.mdcValues("correlationId"));
            assertThat(call.headers().values()).allSatisfy(values ->
                    assertThat(values).noneMatch(value -> value.contains(fieldValue)));
            var response = result.getResponse();
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getHeaderNames()).allSatisfy(name ->
                    assertThat(response.getHeaders(name)).noneMatch(value -> value.contains(fieldValue)));
        }
    }

    /** As chaves de campo do MDC de cada evento (sem o Correlation ID nem as do tracing). */
    private static List<Map<String, String>> mdc(List<ILoggingEvent> events) {
        return events.stream().map(event -> {
            Map<String, String> fields = new HashMap<>(event.getMDCPropertyMap());
            fields.keySet().removeAll(List.of("correlationId", "traceId", "spanId"));
            return Map.copyOf(fields);
        }).toList();
    }

    private static List<String> allMdcValues(CapturedLogs... logs) {
        return java.util.Arrays.stream(logs)
                .flatMap(captured -> captured.events().stream())
                .flatMap(event -> event.getMDCPropertyMap().values().stream())
                .toList();
    }
}
