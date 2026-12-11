package io.github.fcamargosribeiro.observability.componenttest;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Valores inválidos de campos de header da SPEC-003 (seam 1): o campo é omitido, e o starter emite exatamente um
 * DEBUG por campo, com o nome e o motivo, nunca o valor (CA-08, RF-09).
 */
@SpringBootTest(classes = ComponentTestApplication.class)
@AutoConfigureMockMvc
@Import(ContextFieldsProbeConfiguration.class)
@TestPropertySource(properties = {
        "context-aware.fields.channel-id.header=X-Channel-Id",
        "context-aware.fields.channel-id.policy=ALLOW",
        "context-aware.fields.legacy-id.header=X-Legacy-Id",
        "context-aware.fields.legacy-id.policy=DROP"
})
class HeaderFieldValidationComponentTest {

    private static final String STARTER_LOGGERS = "io.github.fcamargosribeiro.observability";
    private static final String TEST_LOGGERS = HeaderFieldValidationComponentTest.class.getPackageName() + ".";
    private static final String FORGED_MARKER = "FORJADO";

    @Autowired
    private MockMvc mvc;

    // CA-08 (header): o campo é omitido, com exatamente um DEBUG com o nome, o motivo e o Correlation ID, sem o valor
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidHeaderFieldValues")
    void givenAllowHeaderField_whenRequestCarriesAnInvalidValue_thenFieldIsOmittedWithSingleDebugWithoutTheValue(
            String description, List<String> receivedLines, String expectedReason) throws Exception {
        // given
        MockHttpServletRequestBuilder request = get("/probe/fields");
        receivedLines.forEach(line -> request.header("X-Channel-Id", line));

        // when
        MvcResult result;
        List<ILoggingEvent> starterEvents;
        List<String> endpointChannelIds;
        try (CapturedLogs endpointLogs = CapturedLogs.of(ContextFieldsProbeController.LOG);
             CapturedLogs captured = CapturedLogs.atDebug(STARTER_LOGGERS)) {
            result = mvc.perform(request).andReturn();
            starterEvents = captured.eventsOutside(TEST_LOGGERS);
            endpointChannelIds = endpointLogs.mdcValues("channel-id");
        }

        // then: a requisição segue normalmente, sem o campo
        var response = result.getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{}");
        assertThat(endpointChannelIds).containsExactly((String) null);
        String correlationId = response.getHeader("X-Correlation-Id");
        assertThat(starterEvents).singleElement().satisfies(diagnostic -> {
            assertThat(diagnostic.getLevel()).isEqualTo(Level.DEBUG);
            assertThat(diagnostic.getFormattedMessage())
                    .contains("channel-id").contains(expectedReason).doesNotContain(FORGED_MARKER);
            assertThat(diagnostic.getMDCPropertyMap()).containsEntry("correlationId", correlationId);
            assertThat(diagnostic.getMDCPropertyMap().values()).noneMatch(value -> value.contains(FORGED_MARKER));
        });
    }

    static Stream<Arguments> invalidHeaderFieldValues() {
        return Stream.of(
                Arguments.of("espaço interno", List.of(FORGED_MARKER + " 1"), "INVALID_FORMAT"),
                Arguments.of("duas linhas", List.of(FORGED_MARKER + "-a", FORGED_MARKER + "-b"), "REPEATED"),
                Arguments.of("valores separados por vírgula",
                        List.of(FORGED_MARKER + "-a, " + FORGED_MARKER + "-b"), "REPEATED"));
    }

    // CA-08 (header): header vazio e campo DROP não geram evento
    @Test
    void givenEmptyHeaderAndDropField_whenRequestArrives_thenNoFieldAndNoDiagnostic() throws Exception {
        // given
        var request = get("/probe/fields").header("X-Channel-Id", "").header("X-Legacy-Id", "legado-1");

        // when
        MvcResult result;
        List<ILoggingEvent> starterEvents;
        try (CapturedLogs captured = CapturedLogs.atDebug(STARTER_LOGGERS)) {
            result = mvc.perform(request).andReturn();
            starterEvents = captured.eventsOutside(TEST_LOGGERS);
        }

        // then
        assertThat(result.getResponse().getContentAsString()).isEqualTo("{}");
        assertThat(starterEvents).isEmpty();
    }

    // CA-08 e RF-04: um campo DROP não gera evento nem com o header repetido (F3.9: desligado sem deixar rastro)
    @ParameterizedTest(name = "{0}")
    @MethodSource("repeatedDropHeaders")
    void givenDropFieldWithRepeatedHeader_whenRequestArrives_thenNoFieldAndNoDiagnostic(
            String description, List<String> receivedLines) throws Exception {
        // given
        MockHttpServletRequestBuilder request = get("/probe/fields");
        receivedLines.forEach(line -> request.header("X-Legacy-Id", line));

        // when
        MvcResult result;
        List<ILoggingEvent> starterEvents;
        try (CapturedLogs captured = CapturedLogs.atDebug(STARTER_LOGGERS)) {
            result = mvc.perform(request).andReturn();
            starterEvents = captured.eventsOutside(TEST_LOGGERS);
        }

        // then
        assertThat(result.getResponse().getContentAsString()).isEqualTo("{}");
        assertThat(starterEvents).isEmpty();
    }

    static Stream<Arguments> repeatedDropHeaders() {
        return Stream.of(
                Arguments.of("duas linhas", List.of("legado-1", "legado-2")),
                Arguments.of("vírgula", List.of("legado-1, legado-2")));
    }
}
