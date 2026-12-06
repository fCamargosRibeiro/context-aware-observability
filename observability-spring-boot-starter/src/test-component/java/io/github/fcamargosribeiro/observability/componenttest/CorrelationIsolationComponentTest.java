package io.github.fcamargosribeiro.observability.componenttest;

import ch.qos.logback.classic.spi.ILoggingEvent;
import io.github.fcamargosribeiro.observability.context.api.ContextScope;
import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Restauração e isolamento na borda HTTP (ticket 04): o Correlation ID de uma requisição não sobra para a próxima
 * nem se mistura com o de outra.
 */
@SpringBootTest(classes = ComponentTestApplication.class)
@AutoConfigureMockMvc
@TestPropertySource(properties = "context-aware.correlation.trust-inbound=true")
class CorrelationIsolationComponentTest {

    @Autowired
    private MockMvc mvc;

    private CapturedLogs endpointLogs;

    @BeforeEach
    void captureLogs() {
        endpointLogs = CapturedLogs.of(ProbeController.LOG);
    }

    @AfterEach
    void releaseLogs() {
        endpointLogs.close();
    }

    // CA-08, exceção tratada pelo @ControllerAdvice
    @Test
    void givenOuterContextOpenedByCoreApi_whenEndpointThrowsHandledException_then4xxCarriesLoggedIdAndOuterContextReturns()
            throws Exception {
        // given
        try (ContextScope outer = ExecutionContext.empty().withCorrelationId("externo").open()) {

            // when
            MvcResult result = mvc.perform(get("/probe/fail-handled")).andReturn();

            // then
            String loggedId = assertThat(endpointLogs.mdcValues("correlationId")).singleElement().actual();
            assertThat(result.getResponse().getStatus()).isEqualTo(409);
            assertThat(loggedId).isNotEqualTo("externo");
            assertThat(result.getResponse().getHeaders("X-Correlation-Id")).containsExactly(loggedId);
            assertThat(ExecutionContext.current().correlationId()).contains("externo");
        }
    }

    // CA-08, exceção sem tratamento
    @Test
    void givenOuterContextOpenedByCoreApi_whenEndpointThrowsUnhandledException_thenExceptionPropagatesAndOuterContextReturns() {
        // given
        try (ContextScope outer = ExecutionContext.empty().withCorrelationId("externo").open()) {

            // when / then
            assertThatThrownBy(() -> mvc.perform(get("/probe/fail")))
                    .hasRootCauseInstanceOf(IllegalStateException.class);
            assertThat(ExecutionContext.current().correlationId()).contains("externo");
            assertThat(endpointLogs.mdcValues("correlationId")).singleElement().isNotEqualTo("externo");
        }
    }

    // CA-14, reutilização de thread
    @Test
    void givenSingleThreadExecutor_whenRequestWithIdIsFollowedByRequestWithoutHeader_thenNothingLeaksBetweenThem()
            throws Exception {
        // given
        ExecutorService singleThread = Executors.newSingleThreadExecutor();
        try (CapturedLogs outsideLogs = CapturedLogs.of(OUTSIDE)) {

            // when
            MvcResult first = onThread(singleThread, () -> {
                MvcResult result = mvc.perform(get("/probe").header("X-Correlation-Id", "id-a")).andReturn();
                OUTSIDE.info("after request A");
                return result;
            });
            MvcResult second = onThread(singleThread, () -> {
                MvcResult result = mvc.perform(get("/probe")).andReturn();
                OUTSIDE.info("after request B");
                return result;
            });

            // then
            String idOfB = second.getResponse().getHeader("X-Correlation-Id");
            assertThat(first.getResponse().getHeader("X-Correlation-Id")).isEqualTo("id-a");
            assertThat(idOfB).isNotEqualTo("id-a");
            assertThat(endpointLogs.mdcValues("correlationId")).containsExactly("id-a", idOfB);
            assertThat(outsideLogs.mdcValues("correlationId")).containsExactly(null, null);
        } finally {
            singleThread.shutdownNow();
        }
    }

    // CA-14, valor preexistente de outro instrumentador no MDC
    @Test
    void givenPreexistingCorrelationIdInMdc_whenRequestEndsNormallyOrByException_thenNextEventOutsideFilterUsesItAgain()
            throws Exception {
        // given
        ExecutorService singleThread = Executors.newSingleThreadExecutor();
        try (CapturedLogs outsideLogs = CapturedLogs.of(OUTSIDE)) {

            // when
            onThread(singleThread, () -> {
                MDC.put("correlationId", "externo");
                try {
                    mvc.perform(get("/probe")).andReturn();
                    OUTSIDE.info("after normal end");
                    assertThatThrownBy(() -> mvc.perform(get("/probe/fail")))
                            .hasRootCauseInstanceOf(IllegalStateException.class);
                    OUTSIDE.info("after end by exception");
                } finally {
                    MDC.remove("correlationId");
                }
                return null;
            });

            // then
            assertThat(endpointLogs.mdcValues("correlationId")).hasSize(2).doesNotContain("externo");
            assertThat(outsideLogs.mdcValues("correlationId")).containsExactly("externo", "externo");
        } finally {
            singleThread.shutdownNow();
        }
    }

    // CA-15
    @Nested
    @Import(ConcurrencyBarrierConfiguration.class)
    class GivenConcurrentRequests {

        @Autowired
        private MockMvc mvc;

        @Autowired
        private CyclicBarrier concurrencyBarrier;

        /** A barreira é singleton do contexto em cache: uma execução que a quebrou não pode contaminar a próxima. */
        @BeforeEach
        void resetBarrier() {
            concurrencyBarrier.reset();
        }

        @Test
        void whenTheyOverlapInsideTheEndpoint_thenEachRequestKeepsItsOwnIdInEveryEvent() throws Exception {
            // given
            int requests = ConcurrencyBarrierConfiguration.CONCURRENT_REQUESTS;
            ExecutorService pool = Executors.newFixedThreadPool(requests);
            try {
                // when
                List<Future<MvcResult>> results = new ArrayList<>();
                for (int n = 0; n < requests; n++) {
                    var request = get("/probe/concurrent").param("n", String.valueOf(n)).header("X-Correlation-Id", "id-" + n);
                    results.add(pool.submit(() -> mvc.perform(request).andReturn()));
                }

                // then
                for (int n = 0; n < requests; n++) {
                    MvcResult result = results.get(n).get(30, TimeUnit.SECONDS);
                    assertThat(result.getResponse().getContentAsString()).isEqualTo("id-" + n);
                    assertThat(result.getResponse().getHeaders("X-Correlation-Id")).containsExactly("id-" + n);
                }
                List<ILoggingEvent> events = endpointLogs.events();
                assertThat(events).hasSize(2 * requests).allSatisfy(event -> assertThat(event.getMDCPropertyMap())
                        .containsEntry("correlationId", "id-" + event.getArgumentArray()[0]));
            } finally {
                pool.shutdownNow();
            }
        }
    }

    private static final Logger OUTSIDE = LoggerFactory.getLogger(CorrelationIsolationComponentTest.class);

    private static <T> T onThread(ExecutorService thread, Callable<T> task) throws Exception {
        return thread.submit(task).get(30, TimeUnit.SECONDS);
    }
}
