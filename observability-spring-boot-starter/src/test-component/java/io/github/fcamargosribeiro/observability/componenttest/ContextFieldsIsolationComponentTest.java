package io.github.fcamargosribeiro.observability.componenttest;

import ch.qos.logback.classic.spi.ILoggingEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.skyscreamer.jsonassert.JSONAssert;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Isolamento, concorrência e escopos aninhados com os campos da SPEC-003 (CAs 10, 11 e 13): os campos de uma
 * requisição não sobram para a próxima, não se misturam com os de outra e saem de cena dentro de um escopo vazio.
 */
@SpringBootTest(classes = ComponentTestApplication.class)
@AutoConfigureMockMvc
@Import(ContextFieldsProbeConfiguration.class)
@TestPropertySource(properties = {
        "context-aware.fields.channel-id.header=X-Channel-Id",
        "context-aware.fields.channel-id.policy=ALLOW",
        "context-aware.fields.end-to-end-id.policy=ALLOW"
})
class ContextFieldsIsolationComponentTest {

    private static final Logger OUTSIDE = LoggerFactory.getLogger(ContextFieldsIsolationComponentTest.class);

    @Autowired
    private MockMvc mvc;

    // CA-10: a segunda requisição, na mesma thread, não traz nenhum campo da primeira
    @Test
    void givenSingleThreadExecutor_whenRequestWithFieldsIsFollowedByRequestWithout_thenNoFieldLeaks() throws Exception {
        // given
        ExecutorService singleThread = Executors.newSingleThreadExecutor();
        try (CapturedLogs endpoint = CapturedLogs.of(ContextFieldsProbeController.LOG);
             CapturedLogs outside = CapturedLogs.of(OUTSIDE)) {

            // when
            MvcResult first = onThread(singleThread, () -> {
                MvcResult result = mvc.perform(bodyRequest("/probe/body-fields", "E2E-A")
                        .header("X-Channel-Id", "canal-a")).andReturn();
                OUTSIDE.info("after request A");
                return result;
            });
            MvcResult second = onThread(singleThread, () -> {
                MvcResult result = mvc.perform(bodyRequest("/probe/body-fields", null)).andReturn();
                OUTSIDE.info("after request B");
                return result;
            });

            // then
            JSONAssert.assertEquals("{\"channel-id\":\"canal-a\",\"end-to-end-id\":\"E2E-A\"}",
                    first.getResponse().getContentAsString(), true);
            assertThat(second.getResponse().getContentAsString()).isEqualTo("{}");
            assertThat(endpoint.mdcValues("channel-id")).containsExactly("canal-a", null);
            assertThat(endpoint.mdcValues("end-to-end-id")).containsExactly("E2E-A", null);
            assertThat(outside.mdcValues("channel-id")).containsExactly(null, null);
            assertThat(outside.mdcValues("end-to-end-id")).containsExactly(null, null);
        } finally {
            singleThread.shutdownNow();
        }
    }

    // CA-10: o valor preexistente no MDC volta depois de cada requisição, inclusive com exceção tratada e não tratada
    @Test
    void givenPreexistingValuesUnderFieldKeys_whenRequestEndsNormallyOrByException_thenTheyReturnToTheMdc()
            throws Exception {
        // given
        ExecutorService singleThread = Executors.newSingleThreadExecutor();
        try (CapturedLogs endpoint = CapturedLogs.of(ContextFieldsProbeController.LOG);
             CapturedLogs outside = CapturedLogs.of(OUTSIDE)) {

            // when
            onThread(singleThread, () -> {
                MDC.put("channel-id", "externo-canal");
                MDC.put("end-to-end-id", "externo-e2e");
                try {
                    mvc.perform(bodyRequest("/probe/body-fields", "E2E-1").header("X-Channel-Id", "canal-1"))
                            .andReturn();
                    OUTSIDE.info("after normal end");
                    mvc.perform(bodyRequest("/probe/body-fields/fail?handled=true", "E2E-2")
                            .header("X-Channel-Id", "canal-2")).andReturn();
                    OUTSIDE.info("after handled exception");
                    assertThatThrownBy(() -> mvc.perform(bodyRequest("/probe/body-fields/fail?handled=false", "E2E-3")
                            .header("X-Channel-Id", "canal-3")))
                            .hasRootCauseInstanceOf(ContextFieldsProbeController.UnhandledBodyProbeException.class);
                    OUTSIDE.info("after unhandled exception");
                } finally {
                    MDC.remove("channel-id");
                    MDC.remove("end-to-end-id");
                }
                return null;
            });

            // then: dentro de cada requisição, os valores dela; fora, os preexistentes
            assertThat(endpoint.mdcValues("channel-id")).containsExactly("canal-1", "canal-2", "canal-3");
            assertThat(endpoint.mdcValues("end-to-end-id")).containsExactly("E2E-1", "E2E-2", "E2E-3");
            assertThat(outside.mdcValues("channel-id")).containsExactly("externo-canal", "externo-canal",
                    "externo-canal");
            assertThat(outside.mdcValues("end-to-end-id")).containsExactly("externo-e2e", "externo-e2e",
                    "externo-e2e");
        } finally {
            singleThread.shutdownNow();
        }
    }

    // CA-13: dentro de um escopo vazio, nenhum campo; depois de fechá-lo, os campos voltam
    @Test
    void givenNestedScopeWithEmptyContext_whenEndpointLogsInsideAndAfterIt_thenFieldsLeaveAndReturn() throws Exception {
        // given
        try (CapturedLogs endpoint = CapturedLogs.of(ContextFieldsProbeController.LOG)) {

            // when
            mvc.perform(bodyRequest("/probe/body-fields/nested", "E2E-1").header("X-Channel-Id", "canal-1"))
                    .andReturn();

            // then
            assertThat(endpoint.events()).extracting(ILoggingEvent::getFormattedMessage)
                    .containsExactly("before nested scope", "inside nested scope", "after nested scope");
            assertThat(endpoint.mdcValues("channel-id")).containsExactly("canal-1", null, "canal-1");
            assertThat(endpoint.mdcValues("end-to-end-id")).containsExactly("E2E-1", null, "E2E-1");
        }
    }

    // CA-11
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
        void whenTheyOverlapInsideTheEndpoint_thenEachEventCarriesExactlyItsOwnFields() throws Exception {
            // given
            int requests = ConcurrencyBarrierConfiguration.CONCURRENT_REQUESTS;
            ExecutorService pool = Executors.newFixedThreadPool(requests);
            try (CapturedLogs endpoint = CapturedLogs.of(ContextFieldsProbeController.LOG)) {

                // when
                List<Future<MvcResult>> results = new ArrayList<>();
                for (int n = 0; n < requests; n++) {
                    var request = bodyRequest("/probe/body-fields/concurrent?n=" + n, "E2E-" + n)
                            .header("X-Channel-Id", "canal-" + n);
                    results.add(pool.submit(() -> mvc.perform(request).andReturn()));
                }

                // then
                for (int n = 0; n < requests; n++) {
                    MvcResult result = results.get(n).get(30, TimeUnit.SECONDS);
                    String expected = "{\"channel-id\":\"canal-%d\",\"end-to-end-id\":\"E2E-%d\"}".formatted(n, n);
                    JSONAssert.assertEquals(expected,
                            result.getResponse().getContentAsString(), true);
                }
                assertThat(endpoint.events()).hasSize(2 * requests).allSatisfy(event -> {
                    Object n = event.getArgumentArray()[0];
                    assertThat(event.getMDCPropertyMap())
                            .containsAllEntriesOf(Map.of("channel-id", "canal-" + n, "end-to-end-id", "E2E-" + n));
                });
            } finally {
                pool.shutdownNow();
            }
        }
    }

    /** Um {@code POST} com o body de prova; com {@code endToEndId} nulo, o body vem sem nenhum campo. */
    private static MockHttpServletRequestBuilder bodyRequest(String path, String endToEndId) {
        String body = endToEndId == null ? "{}" : "{\"endToEndId\": \"%s\"}".formatted(endToEndId);
        return post(path).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static <T> T onThread(ExecutorService thread, Callable<T> task) throws Exception {
        return thread.submit(task).get(30, TimeUnit.SECONDS);
    }
}
