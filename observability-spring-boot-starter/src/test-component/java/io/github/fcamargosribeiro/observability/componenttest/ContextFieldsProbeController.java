package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Endpoint de prova da SPEC-003: registra um evento e devolve os campos do contexto lidos pela API do core.
 * <p>
 * {@link TestComponent} tira o controller da varredura da aplicação de teste: ele só existe nos contextos que
 * importam {@link ContextFieldsProbeConfiguration}.
 */
@TestComponent
@RestController
class ContextFieldsProbeController {

    static final Logger LOG = LoggerFactory.getLogger(ContextFieldsProbeController.class);

    @GetMapping("/probe/fields")
    Map<String, String> fields() {
        LOG.info("fields probe handled");
        return ExecutionContext.current().fields();
    }
}
