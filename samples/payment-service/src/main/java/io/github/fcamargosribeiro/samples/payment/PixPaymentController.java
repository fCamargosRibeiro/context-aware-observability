package io.github.fcamargosribeiro.samples.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

/**
 * Consulta de um pagamento Pix fictício. O endpoint só registra um log: o Correlation ID aparece na linha sem
 * nenhum código de correlação aqui. O {@code endToEndId} é uma chave de domínio do exemplo, nunca da biblioteca
 * (ADR-0006).
 */
@RestController
class PixPaymentController {

    private static final Logger LOG = LoggerFactory.getLogger(PixPaymentController.class);

    @GetMapping("/pix/payments/{endToEndId}")
    PixPayment payment(@PathVariable("endToEndId") String endToEndId) {
        LOG.info("Pix payment queried");
        return new PixPayment(endToEndId, new BigDecimal("150.00"), "SETTLED");
    }

    /** Dados fictícios: valor e situação fixos, sem pagador nem recebedor. */
    record PixPayment(String endToEndId, BigDecimal amount, String status) {
    }
}
