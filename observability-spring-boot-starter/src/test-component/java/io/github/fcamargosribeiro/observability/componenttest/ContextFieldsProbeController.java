package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import io.github.fcamargosribeiro.observability.extraction.api.ContextField;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;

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
