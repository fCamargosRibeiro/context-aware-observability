package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.context.api.ContextScope;
import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

/**
 * Endpoint de prova: registra um evento de log e devolve o Correlation ID lido pela API pública do core.
 */
@RestController
class ProbeController {

    static final Logger LOG = LoggerFactory.getLogger(ProbeController.class);

    /** Só existe nos contextos que importam {@link ConcurrencyBarrierConfiguration} (CA-15). */
    private final ObjectProvider<CyclicBarrier> concurrencyBarrier;

    ProbeController(ObjectProvider<CyclicBarrier> concurrencyBarrier) {
        this.concurrencyBarrier = concurrencyBarrier;
    }

    /**
     * Registra um evento, espera na barreira até todas as requisições concorrentes estarem aqui, registra outro
     * evento e devolve o Correlation ID lido pela API do core.
     */
    @GetMapping("/probe/concurrent")
    String concurrent(@RequestParam("n") int n) throws Exception {
        LOG.info("concurrent request {} arrived", n);
        concurrencyBarrier.getObject().await(10, TimeUnit.SECONDS);
        LOG.info("concurrent request {} resumed", n);
        return ExecutionContext.current().correlationId().orElse("");
    }

    @GetMapping("/probe")
    String probe() {
        LOG.info("probe handled");
        return ExecutionContext.current().correlationId().orElse("");
    }

    /**
     * Instrumentação própria da aplicação: grava o seu {@code X-Correlation-Id} na resposta e o seu
     * {@code correlationId} no MDC do evento (CA-13).
     */
    @GetMapping("/probe/own-correlation")
    void ownCorrelation(HttpServletResponse response) {
        response.setHeader("X-Correlation-Id", APP_DEFINED_ID);
        MDC.put("correlationId", APP_DEFINED_ID);
        try {
            LOG.info("probe with its own correlation");
        } finally {
            MDC.remove("correlationId");
        }
    }

    static final String APP_DEFINED_ID = "app-defined-id";

    /**
     * Lê o {@code X-Correlation-Id} já gravado na resposta ao entrar, substitui-o por {@code app-value} e devolve o
     * valor lido (CA-11).
     */
    @GetMapping("/probe/replace-header")
    String replaceHeader(HttpServletResponse response) {
        String observedOnEntry = response.getHeader("X-Correlation-Id");
        response.setHeader("X-Correlation-Id", "app-value");
        return observedOnEntry;
    }

    /** Registra um evento e lança uma exceção que nenhum handler da aplicação trata. */
    @GetMapping("/probe/fail")
    void fail() {
        LOG.info("probe failing");
        throw new IllegalStateException("falha planejada da prova");
    }

    /** Registra um evento, limpa a resposta (headers incluídos) e lança uma exceção que nenhum handler trata. */
    @GetMapping("/probe/fail-after-reset")
    void failAfterReset(HttpServletResponse response) {
        LOG.info("probe failing after response reset");
        response.reset();
        throw new IllegalStateException("falha planejada da prova");
    }

    /** Registra um evento e lança uma exceção que o {@link ProbeExceptionHandler} converte em 409. */
    @GetMapping("/probe/fail-handled")
    void failHandled() {
        LOG.info("probe failing with handled exception");
        throw new HandledProbeException();
    }

    static final class HandledProbeException extends RuntimeException {
    }

    /** Registra um evento antes, dentro e depois de um escopo aninhado com o ID {@code B}, aberto pela API do core. */
    @GetMapping("/probe/nested")
    void nested() {
        LOG.info("before nested scope");
        try (ContextScope scope = ExecutionContext.current().withCorrelationId("B").open()) {
            LOG.info("inside nested scope");
        }
        LOG.info("after nested scope");
    }
}
