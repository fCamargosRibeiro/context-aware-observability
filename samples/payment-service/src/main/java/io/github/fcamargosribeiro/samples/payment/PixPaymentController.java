package io.github.fcamargosribeiro.samples.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;

/**
 * Consulta de um pagamento Pix fictício. O endpoint registra um log e consulta a conta recebedora no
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

    /** Dados fictícios: valor e situação fixos, sem pagador. */
    record PixPayment(String endToEndId, BigDecimal amount, String status, Account receiverAccount) {
    }

    /** A conta como o account-service a devolve. */
    record Account(String accountId, String status) {
    }
}
