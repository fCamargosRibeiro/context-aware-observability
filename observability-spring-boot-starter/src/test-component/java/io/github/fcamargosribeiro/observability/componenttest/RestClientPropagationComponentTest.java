package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.ReceivedCall;
import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.RecordingReceiver;
import io.github.fcamargosribeiro.observability.context.api.ContextScope;
import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Propagação de saída do Correlation ID pelo {@code RestClient} do builder auto-configurado (SPEC-002, seam 1):
 * o que o destinatário HTTP local recebe na rede, comparado com os eventos de log do endpoint e com a resposta.
 */
@SpringBootTest(classes = ComponentTestApplication.class)
@AutoConfigureMockMvc
@Import(OutboundReceiverConfiguration.class)
class RestClientPropagationComponentTest {

    private static final String LIBRARY_PACKAGE = "io.github.fcamargosribeiro.observability";

    /** Loggers da aplicação de teste, que ficam sob o pacote da biblioteca mas não são do starter. */
    private static final String TEST_APPLICATION_PACKAGE = LIBRARY_PACKAGE + ".componenttest";

    /** {@code traceparent} W3C de entrada, com um trace conhecido e amostrado. */
    private static final String KNOWN_TRACE_ID = "0af7651916cd43dd8448eb211c80319c";
    private static final String KNOWN_TRACEPARENT = "00-" + KNOWN_TRACE_ID + "-b7ad6b7169203331-01";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RecordingReceiver receiver;

    @Autowired
    private RestClient.Builder restClientBuilder;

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

    // CA-09: o reenvio da chave dentro do baggage W3C é a limitação aceita do ADR-0009 e não é verificado
    @Test
    void givenForgedIdInTheHeaderAndInW3cBaggage_whenEndpointCalls_thenTheCorrelationHeaderCarriesExactlyTheLoggedId()
            throws Exception {
        // given: confiança desligada (padrão) e o ID forjado também no baggage W3C de entrada
        String callId = UUID.randomUUID().toString();

        // when
        MvcResult result = mvc.perform(get("/probe/outbound").param("call", callId)
                .header("X-Correlation-Id", "forjado")
                .header("baggage", "X-Correlation-Id=forjado")).andReturn();

        // then
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        String loggedId = assertThat(endpointLogs.mdcValues("correlationId")).singleElement().isNotNull().actual();
        ReceivedCall call = assertThat(receiver.callsWith(callId)).singleElement().actual();
        assertThat(call.values("X-Correlation-Id")).containsExactly(loggedId);
        assertThat(loggedId).isNotEqualTo("forjado");
    }

    // CA-18 da SPEC-002, no seam 1
    @Test
    void givenCodeThatOpensAScopeWithCrLf_whenItIsAboutToCall_thenBuildingTheContextFailsAndNoCallReachesTheReceiver() {
        // given
        String callId = UUID.randomUUID().toString();

        // when / then
        assertThatThrownBy(() -> mvc.perform(get("/probe/outbound/invalid-scope").param("call", callId)))
                .hasRootCauseInstanceOf(IllegalArgumentException.class)
                .rootCause().hasMessageContaining("control character").message().doesNotContain("forjado");
        assertThat(receiver.callsWith(callId)).isEmpty();
    }

    // CA-04
    @Test
    void givenCodeOutsideAnyRequestOrScope_whenItCallsThroughAutoConfiguredBuilder_thenNoCorrelationHeaderUntilItOpensAScope()
            throws Exception {
        // given: código fora de requisição numa thread própria, com tracing ativo e sem span prévio
        RestClient client = restClientBuilder.build();
        String callId = UUID.randomUUID().toString();
        ExecutorService thread = Executors.newSingleThreadExecutor();
        try (CapturedLogs starterLogs = CapturedLogs.atDebug(LIBRARY_PACKAGE)) {
            // when
            thread.submit(() -> {
                client.get().uri(receiver.uriFor(callId)).retrieve().toBodilessEntity();
                try (ContextScope scope = ExecutionContext.empty().withCorrelationId("job-1").open()) {
                    client.get().uri(receiver.uriFor(callId)).retrieve().toBodilessEntity();
                }
            }).get(30, TimeUnit.SECONDS);

            // then
            List<ReceivedCall> calls = receiver.callsWith(callId);
            assertThat(calls).hasSize(2);
            assertThat(calls.getFirst().values("X-Correlation-Id")).isEmpty();
            assertThat(calls.getFirst().values("traceparent")).as("tracing ativo na chamada").hasSize(1);
            assertThat(calls.getLast().values("X-Correlation-Id")).containsExactly("job-1");
            assertThat(starterLogs.eventsOutside(TEST_APPLICATION_PACKAGE)).isEmpty();
        } finally {
            thread.shutdownNow();
        }
    }

    // CA-05
    @Nested
    @Import(CallAfterCorrelationFilterConfiguration.class)
    class GivenOutboundCallAfterTheCorrelationFilterInsideTheHttpSpan {

        @Test
        void whenTheCallIsMadeAfterTheRequestScopeClosed_thenItCarriesNoCorrelationHeaderButKeepsTheTrace()
                throws Exception {
            // given: o escopo da requisição fecha antes da chamada, e o span HTTP de entrada continua ativo
            String callId = UUID.randomUUID().toString();

            // when
            MvcResult result = mvc.perform(get("/probe").param("call", callId)
                    .header("traceparent", KNOWN_TRACEPARENT)).andReturn();

            // then
            assertThat(result.getResponse().getStatus()).isEqualTo(200);
            ReceivedCall call = assertThat(receiver.callsWith(callId)).singleElement().actual();
            assertThat(call.values("X-Correlation-Id")).isEmpty();
            assertThat(call.values("traceparent")).singleElement(as(InstanceOfAssertFactories.STRING))
                    .startsWith("00-" + KNOWN_TRACE_ID + "-");
        }
    }

    // CA-06
    @Nested
    @TestPropertySource(properties = {
            "context-aware.correlation.header=X-Fluxo",
            "context-aware.correlation.trust-inbound=true"})
    class GivenCustomCorrelationHeader {

        @Test
        void whenEndpointCallsThroughAutoConfiguredBuilder_thenReceiverGetsTheIdUnderTheConfiguredNameOnly()
                throws Exception {
            // given: header configurado X-Fluxo e a entrada custom-1 aceita pela política de confiança
            String callId = UUID.randomUUID().toString();

            // when
            MvcResult result = mvc.perform(get("/probe/outbound").param("call", callId)
                    .header("X-Fluxo", "custom-1")).andReturn();

            // then
            assertThat(result.getResponse().getStatus()).isEqualTo(200);
            ReceivedCall call = assertThat(receiver.callsWith(callId)).singleElement().actual();
            assertThat(call.values("X-Fluxo")).containsExactly("custom-1");
            assertThat(call.values("X-Correlation-Id")).isEmpty();
        }
    }

    // CA-07
    @Nested
    @TestPropertySource(properties = {
            "management.tracing.baggage.remote-fields=X-Other",
            "management.tracing.sampling.probability=1.0"})
    class GivenIndependentBaggageFieldConfiguredByTheApplication {

        @Test
        void whenEndpointCallsThroughAutoConfiguredBuilder_thenTraceAndIndependentFieldArriveIntact() throws Exception {
            // given: entrada com trace conhecido e o campo independente X-Other
            String callId = UUID.randomUUID().toString();

            // when
            MvcResult result = mvc.perform(get("/probe/outbound").param("call", callId)
                    .header("traceparent", KNOWN_TRACEPARENT)
                    .header("X-Other", "other-1")).andReturn();

            // then
            assertThat(result.getResponse().getStatus()).isEqualTo(200);
            String loggedId = assertThat(endpointLogs.mdcValues("correlationId")).singleElement().isNotNull().actual();
            ReceivedCall call = assertThat(receiver.callsWith(callId)).singleElement().actual();
            assertThat(call.values("traceparent")).singleElement(as(InstanceOfAssertFactories.STRING))
                    .startsWith("00-" + KNOWN_TRACE_ID + "-");
            assertThat(call.values("X-Other")).containsExactly("other-1");
            assertThat(call.values("X-Correlation-Id")).containsExactly(loggedId);
            assertThat(w3cBaggageKeys(call)).as("RF-05: o starter não grava o ID no baggage")
                    .noneMatch("X-Correlation-Id"::equalsIgnoreCase);
        }
    }

    /** Chaves das entradas do header W3C {@code baggage} recebido ({@code chave=valor;propriedades}, separadas por vírgula). */
    private static List<String> w3cBaggageKeys(ReceivedCall call) {
        return call.values("baggage").stream()
                .flatMap(header -> Stream.of(header.split(",")))
                .map(entry -> entry.split("[=;]", 2)[0].strip())
                .filter(key -> !key.isEmpty())
                .toList();
    }

    // CA-08: o spike 02 mostrou que management.tracing.enabled=false ainda produzia traceparent
    @Nested
    @TestPropertySource(properties = "spring.autoconfigure.exclude="
            + "org.springframework.boot.micrometer.tracing.opentelemetry.autoconfigure.OpenTelemetryTracingAutoConfiguration")
    class GivenTracingDisabled {

        // CA-08, cenário do CA-01
        @Test
        void whenForgedInboundIdArrivesAndEndpointCalls_thenReceiverGetsExactlyTheLoggedIdAndNoTraceparent()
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
            assertThat(call.values("traceparent")).isEmpty();
        }

        // CA-08, cenário do CA-04
        @Test
        void whenCodeOutsideAnyRequestCallsWithoutAndThenWithAScope_thenOnlyTheScopedCallCarriesTheIdAndNoneHasTraceparent()
                throws Exception {
            // given: código fora de requisição numa thread própria
            RestClient client = restClientBuilder.build();
            String callId = UUID.randomUUID().toString();
            ExecutorService thread = Executors.newSingleThreadExecutor();
            try (CapturedLogs starterLogs = CapturedLogs.atDebug(LIBRARY_PACKAGE)) {
                // when
                thread.submit(() -> {
                    client.get().uri(receiver.uriFor(callId)).retrieve().toBodilessEntity();
                    try (ContextScope scope = ExecutionContext.empty().withCorrelationId("job-1").open()) {
                        client.get().uri(receiver.uriFor(callId)).retrieve().toBodilessEntity();
                    }
                }).get(30, TimeUnit.SECONDS);

                // then
                List<ReceivedCall> calls = receiver.callsWith(callId);
                assertThat(calls).extracting(call -> call.values("X-Correlation-Id"))
                        .containsExactly(List.of(), List.of("job-1"));
                assertThat(calls).extracting(call -> call.values("traceparent")).containsOnly(List.of());
                assertThat(starterLogs.eventsOutside(TEST_APPLICATION_PACKAGE)).isEmpty();
            } finally {
                thread.shutdownNow();
            }
        }

        // CA-08, cenário do CA-02
        @Nested
        @TestPropertySource(properties = "context-aware.correlation.trust-inbound=true")
        class GivenTrustInboundEnabled {

            @Test
            void whenOneCallDefinesTheHeaderAndTheNextDoesNot_thenFirstCarriesTheAppValueAndSecondTheScopeId()
                    throws Exception {
                // given: entrada "A" aceita pela política de confiança
                String callId = UUID.randomUUID().toString();

                // when
                MvcResult result = mvc.perform(get("/probe/outbound/explicit-header").param("call", callId)
                        .param("headerName", "X-Correlation-Id").param("value", "B")
                        .header("X-Correlation-Id", "A")).andReturn();

                // then
                assertThat(result.getResponse().getStatus()).isEqualTo(200);
                List<ReceivedCall> calls = receiver.callsWith(callId);
                assertThat(calls).extracting(call -> call.values("X-Correlation-Id"))
                        .containsExactly(List.of("B"), List.of("A"));
                assertThat(calls).extracting(call -> call.values("traceparent")).containsOnly(List.of());
                assertThat(endpointLogs.mdcValues("correlationId")).containsExactly("A", "A", "A");
                assertThat(result.getResponse().getContentAsString()).isEqualTo("A");
            }
        }
    }

    // CA-12, no seam 1
    @Nested
    @TestPropertySource(properties = "context-aware.propagation.enabled=false")
    class GivenPropagationDisabled {

        @Test
        void whenEndpointCallsInsideTheRequestScope_thenNoCorrelationHeaderLeavesButInboundAndLogsKeepTheId()
                throws Exception {
            // given: propagação desligada, confiança padrão (borda) e um ID recebido, com o escopo da requisição
            // ativo durante a chamada
            String callId = UUID.randomUUID().toString();

            // when
            MvcResult result = mvc.perform(get("/probe/outbound").param("call", callId)
                    .header("X-Correlation-Id", "recebido")).andReturn();

            // then: a entrada segue a política da feature 1 (o ID recebido é descartado), e logs e resposta concordam
            assertThat(result.getResponse().getStatus()).isEqualTo(200);
            String loggedId = assertThat(endpointLogs.mdcValues("correlationId")).singleElement().isNotNull().actual();
            assertThat(loggedId).isNotEqualTo("recebido");
            assertThat(result.getResponse().getHeader("X-Correlation-Id")).isEqualTo(loggedId);
            ReceivedCall call = assertThat(receiver.callsWith(callId)).singleElement().actual();
            assertThat(call.values("X-Correlation-Id")).isEmpty();
        }
    }

    /** CA-17: {@code set} substitui o ID do escopo; {@code add} acrescenta, e o destinatário recebe os dois. */
    static Stream<Arguments> appInterceptorOutcomes() {
        return Stream.of(
                Arguments.of("set", List.of("B")),
                Arguments.of("add", List.of("A", "B")));
    }

    @Nested
    @TestPropertySource(properties = "context-aware.correlation.trust-inbound=true")
    class GivenTrustInboundEnabled {

        // CA-02; o nome do header na chamada vale com qualquer caixa (RF-04)
        @ParameterizedTest
        @ValueSource(strings = {"X-Correlation-Id", "x-correlation-id"})
        void whenOneCallDefinesTheHeaderAndTheNextDoesNot_thenFirstCarriesTheAppValueAndSecondTheScopeId(
                String headerName) throws Exception {
            // given: entrada "A" aceita pela política de confiança
            String callId = UUID.randomUUID().toString();

            // when
            MvcResult result = mvc.perform(get("/probe/outbound/explicit-header").param("call", callId)
                    .param("headerName", headerName).param("value", "B")
                    .header("X-Correlation-Id", "A")).andReturn();

            // then
            assertThat(result.getResponse().getStatus()).isEqualTo(200);
            assertThat(receiver.callsWith(callId)).extracting(call -> call.values("X-Correlation-Id"))
                    .containsExactly(List.of("B"), List.of("A"));
            assertThat(endpointLogs.mdcValues("correlationId")).containsExactly("A", "A", "A");
            assertThat(result.getResponse().getContentAsString()).isEqualTo("A");
        }

        // CA-02, header explícito vazio
        @Test
        void whenOneCallDefinesTheHeaderAsEmpty_thenItDoesNotCarryTheScopeId() throws Exception {
            // given: entrada "A" aceita pela política de confiança
            String callId = UUID.randomUUID().toString();

            // when
            MvcResult result = mvc.perform(get("/probe/outbound/explicit-header").param("call", callId)
                    .param("headerName", "X-Correlation-Id").param("value", "")
                    .header("X-Correlation-Id", "A")).andReturn();

            // then
            assertThat(result.getResponse().getStatus()).isEqualTo(200);
            List<ReceivedCall> calls = receiver.callsWith(callId);
            assertThat(calls).hasSize(2);
            assertThat(calls.getFirst().values("X-Correlation-Id")).doesNotContain("A");
            assertThat(calls.getLast().values("X-Correlation-Id")).containsExactly("A");
        }

        // CA-03
        @ParameterizedTest(name = "exceção dentro do escopo aninhado: {0}")
        @ValueSource(booleans = {false, true})
        void whenCallsAreMadeBeforeInsideAndAfterANestedScope_thenReceiverGetsAThenBThenA(boolean failInsideNested)
                throws Exception {
            // given: entrada "A" aceita pela política de confiança
            String callId = UUID.randomUUID().toString();

            // when
            MvcResult result = mvc.perform(get("/probe/outbound/nested").param("call", callId)
                    .param("fail", String.valueOf(failInsideNested))
                    .header("X-Correlation-Id", "A")).andReturn();

            // then
            assertThat(result.getResponse().getStatus()).isEqualTo(200);
            assertThat(receiver.callsWith(callId)).extracting(call -> call.values("X-Correlation-Id"))
                    .containsExactly(List.of("A"), List.of("B"), List.of("A"));
        }

        // CA-17
        @ParameterizedTest(name = "interceptor da aplicação com {0}")
        @MethodSource("io.github.fcamargosribeiro.observability.componenttest.RestClientPropagationComponentTest#appInterceptorOutcomes")
        void whenAnAppInterceptorAfterTheStarterWritesTheHeader_thenTheAppDecidesWhatTheReceiverGets(
                String mode, List<String> expectedValues) throws Exception {
            // given: entrada "A" aceita pela política de confiança e um interceptor da aplicação que grava "B"
            String callId = UUID.randomUUID().toString();

            // when
            MvcResult result = mvc.perform(get("/probe/outbound/app-interceptor").param("call", callId)
                    .param("mode", mode).header("X-Correlation-Id", "A")).andReturn();

            // then
            assertThat(result.getResponse().getStatus()).isEqualTo(200);
            ReceivedCall call = assertThat(receiver.callsWith(callId)).singleElement().actual();
            assertThat(call.values("X-Correlation-Id")).containsExactlyElementsOf(expectedValues);
        }

        // CA-10. As duas importações ficam explícitas: só com a barreira, a chave do contexto coincide com a do
        // CA-15 da SPEC-001, e o cache entrega um contexto sem o destinatário.
        @Nested
        @Import({OutboundReceiverConfiguration.class, ConcurrencyBarrierConfiguration.class})
        class GivenConcurrentRequests {

            @Autowired
            private CyclicBarrier concurrencyBarrier;

            /** A barreira é singleton do contexto em cache: uma execução que a quebrou não pode contaminar a próxima. */
            @BeforeEach
            void resetBarrier() {
                concurrencyBarrier.reset();
            }

            @Test
            void whenEachMakesAnOutboundCallWhileOthersAreInsideTheEndpoint_thenEachCallCarriesTheIdOfItsRequest()
                    throws Exception {
                // given
                int requests = ConcurrencyBarrierConfiguration.CONCURRENT_REQUESTS;
                String callPrefix = UUID.randomUUID().toString();
                ExecutorService pool = Executors.newFixedThreadPool(requests);
                try {
                    // when
                    List<Future<MvcResult>> results = new ArrayList<>();
                    for (int n = 0; n < requests; n++) {
                        var request = get("/probe/outbound/concurrent").param("call", callPrefix + "-" + n)
                                .header("X-Correlation-Id", "id-" + n);
                        results.add(pool.submit(() -> mvc.perform(request).andReturn()));
                    }

                    // then
                    for (int n = 0; n < requests; n++) {
                        assertThat(results.get(n).get(30, TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(200);
                        ReceivedCall call = assertThat(receiver.callsWith(callPrefix + "-" + n)).singleElement().actual();
                        assertThat(call.values("X-Correlation-Id")).containsExactly("id-" + n);
                    }
                } finally {
                    pool.shutdownNow();
                }
            }
        }
    }
}
