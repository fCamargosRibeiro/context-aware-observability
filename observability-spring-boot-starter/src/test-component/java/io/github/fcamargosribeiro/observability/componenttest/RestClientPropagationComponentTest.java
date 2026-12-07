package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.ReceivedCall;
import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.RecordingReceiver;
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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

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
