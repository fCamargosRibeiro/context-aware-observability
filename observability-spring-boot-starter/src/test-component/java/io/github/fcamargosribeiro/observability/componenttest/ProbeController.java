package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.context.api.ContextScope;
import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoint de prova: registra um evento de log e devolve o Correlation ID lido pela API pública do core.
 */
@RestController
class ProbeController {

    static final Logger LOG = LoggerFactory.getLogger(ProbeController.class);

    @GetMapping("/probe")
    String probe() {
        LOG.info("probe handled");
        return ExecutionContext.current().correlationId().orElse("");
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
