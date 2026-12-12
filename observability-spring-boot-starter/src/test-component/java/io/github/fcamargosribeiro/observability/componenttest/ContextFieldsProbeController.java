package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.context.api.ContextScope;
import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import io.github.fcamargosribeiro.observability.extraction.api.ContextField;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

/**
 * Endpoints de prova da SPEC-003: registram um evento e devolvem os campos do contexto lidos pela API do core.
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

    /** Body de prova com um componente de cada política de body e um sem anotação (CA-07 e CA-08). */
    record ProbeBody(
            @ContextField("end-to-end-id") String endToEndId,
            @ContextField("pix-key") String pixKey,
            @ContextField("payer-document") String payerDocument,
            String amount) {
    }

    @PostMapping("/probe/body-fields")
    Map<String, String> bodyFields(@RequestBody ProbeBody body) {
        LOG.info("body fields probe handled");
        return ExecutionContext.current().fields();
    }

    /**
     * Encaminha a requisição, ainda com o body por ler, para {@code /probe/body-fields} num despacho {@code ASYNC} do
     * contêiner, em que o filtro de correlação não roda.
     */
    @PostMapping("/probe/body-fields/async-dispatch")
    void asyncDispatchToBodyFields(HttpServletRequest request) {
        request.startAsync().dispatch("/probe/body-fields");
    }

    /** Só existe nos contextos que importam {@link ConcurrencyBarrierConfiguration} (CA-11). */
    private final ObjectProvider<CyclicBarrier> concurrencyBarrier;

    ContextFieldsProbeController(ObjectProvider<CyclicBarrier> concurrencyBarrier) {
        this.concurrencyBarrier = concurrencyBarrier;
    }

    /**
     * Lê o body, registra um evento, espera na barreira até todas as requisições concorrentes estarem aqui, registra
     * outro evento e devolve os campos lidos pela API do core (CA-11).
     */
    @PostMapping("/probe/body-fields/concurrent")
    Map<String, String> concurrentBodyFields(@RequestParam("n") int n, @RequestBody ProbeBody body)
            throws Exception {
        LOG.info("concurrent body request {} arrived", n);
        concurrencyBarrier.getObject().await(10, TimeUnit.SECONDS);
        LOG.info("concurrent body request {} resumed", n);
        return ExecutionContext.current().fields();
    }

    /** Registra um evento antes, dentro e depois de um escopo aninhado aberto com um contexto vazio (CA-13). */
    @PostMapping("/probe/body-fields/nested")
    void nestedEmptyScope(@RequestBody ProbeBody body) {
        LOG.info("before nested scope");
        try (ContextScope scope = ExecutionContext.empty().open()) {
            LOG.info("inside nested scope");
        }
        LOG.info("after nested scope");
    }

    /** Logger do {@code @ExceptionHandler} local, fora da hierarquia do logger do endpoint (CA-12). */
    static final Logger HANDLER_LOG =
            LoggerFactory.getLogger(ContextFieldsProbeController.class.getName() + "Handler");

    /** Lê o body, registra um evento e lança uma exceção tratada pelo handler local ou não tratada (CAs 10 e 12). */
    @PostMapping("/probe/body-fields/fail")
    void bodyFieldsFail(@RequestBody ProbeBody body, @RequestParam("handled") boolean handled) {
        LOG.info("body fields probe failing");
        throw handled ? new HandledBodyProbeException() : new UnhandledBodyProbeException();
    }

    @ExceptionHandler(HandledBodyProbeException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    void handleBodyProbe() {
        HANDLER_LOG.info("body probe exception handled");
    }

    /** Tratada só pelo handler local deste controller. */
    static final class HandledBodyProbeException extends RuntimeException {
        HandledBodyProbeException() {
            super("falha planejada e tratada depois da leitura do body");
        }
    }

    /** Sem tratamento: o contêiner encaminha a requisição para a página de erro. */
    static final class UnhandledBodyProbeException extends RuntimeException {
        UnhandledBodyProbeException() {
            super("falha planejada e não tratada depois da leitura do body");
        }
    }

    /** Body de prova com cada componente que não entra no contexto (CA-09). */
    record IssuesBody(
            @ContextField("channel-doc") String channel,
            @ContextField("not-declared") String notDeclared,
            @ContextField("pix-key") String first,
            @ContextField("pix-key") String second,
            @ContextField("amount") BigDecimal amount) {
    }

    @PostMapping("/probe/body-issues")
    Map<String, String> bodyIssues(@RequestBody IssuesBody body) {
        LOG.info("body issues probe handled");
        return ExecutionContext.current().fields();
    }

    /**
     * Body de prova com componentes de campos {@code DROP}: tipo não aceito, nome repetido e campo de header, cada um
     * uma situação que geraria DEBUG se o campo não fosse {@code DROP} (RF-04 e RF-09).
     */
    record DroppedBody(
            @ContextField("legacy-id") BigDecimal legacyAmount,
            @ContextField("legacy-id") String legacyCode,
            @ContextField("legacy-channel") String legacyChannel,
            @ContextField("end-to-end-id") String endToEndId) {
    }

    /** Body de prova com um acessor que lança exceção, com o valor na mensagem (RF-09). */
    record UnreadableBody(
            @ContextField("end-to-end-id") String endToEndId,
            @ContextField("pix-key") String pixKey) {

        @Override
        public String endToEndId() {
            throw new IllegalStateException("cannot expose " + endToEndId);
        }
    }

    @PostMapping("/probe/body-unreadable")
    Map<String, String> bodyUnreadable(@RequestBody UnreadableBody body) {
        LOG.info("body unreadable probe handled");
        return ExecutionContext.current().fields();
    }

    @PostMapping("/probe/body-dropped")
    Map<String, String> bodyDropped(@RequestBody DroppedBody body) {
        LOG.info("body dropped probe handled");
        return ExecutionContext.current().fields();
    }
}
