package io.github.fcamargosribeiro.samples.payment;

import io.github.fcamargosribeiro.observability.extraction.api.ContextField;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;

/**
 * Pedido e consulta de um pagamento Pix fictício. A consulta registra um log e consulta a conta recebedora no
 * {@code account-service} pelo {@link RestClient} do builder auto-configurado. O Correlation ID aparece nas linhas e
 * segue na chamada sem nenhum código de correlação aqui. O {@code endToEndId} e a conta são dados de domínio do
 * exemplo, nunca da biblioteca (ADR-0006).
 */
@RestController
class PixPaymentController {

    private static final Logger LOG = LoggerFactory.getLogger(PixPaymentController.class);

    /** Conta recebedora fictícia, a mesma em todo pagamento do exemplo. */
    private static final String RECEIVER_ACCOUNT = "0001-123456";

    private final RestClient accountService;

    PixPaymentController(RestClient.Builder restClientBuilder,
                         @Value("${account-service.base-url}") String accountServiceUrl) {
        this.accountService = restClientBuilder.baseUrl(accountServiceUrl).build();
    }

    @GetMapping("/pix/payments/{endToEndId}")
    PixPayment payment(@PathVariable("endToEndId") String endToEndId) {
        LOG.info("Pix payment queried");
        Account receiver = accountService.get().uri("/accounts/{accountId}", RECEIVER_ACCOUNT)
                .retrieve().body(Account.class);
        return new PixPayment(endToEndId, new BigDecimal("150.00"), "SETTLED", receiver);
    }

    /**
     * Pedido de pagamento Pix fictício. Os campos de contexto vêm da configuração do exemplo e chegam ao log sem
     * nenhum código aqui: {@code channel-id} pelo header {@code X-Channel-Id} e os anotados abaixo pelo body.
     */
    @PostMapping("/pix/payments")
    @ResponseStatus(HttpStatus.ACCEPTED)
    PixPaymentAccepted requestPayment(@RequestBody PixPaymentRequest request) {
        LOG.info("Pix payment requested");
        return new PixPaymentAccepted(request.endToEndId(), "ACCEPTED");
    }

    /** O pedido; o valor fica sem anotação e fora do contexto. */
    record PixPaymentRequest(
            @ContextField("end-to-end-id") String endToEndId,
            @ContextField("payer-document") String payerDocument,
            @ContextField("pix-key") String pixKey,
            BigDecimal amount) {
    }

    /** A resposta não devolve o documento nem a chave Pix. */
    record PixPaymentAccepted(String endToEndId, String status) {
    }

    /** Dados fictícios: valor e situação fixos, sem pagador. */
    record PixPayment(String endToEndId, BigDecimal amount, String status, Account receiverAccount) {
    }

    /** A conta como o account-service a devolve. */
    record Account(String accountId, String status) {
    }
}
