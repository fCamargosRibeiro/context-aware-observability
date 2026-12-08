package io.github.fcamargosribeiro.samples.account;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Consulta de uma conta fictícia. O endpoint só registra um log: o Correlation ID recebido do chamador aparece na
 * linha sem nenhum código de correlação aqui. O {@code accountId} é dado de domínio do exemplo, nunca da biblioteca
 * (ADR-0006).
 */
@RestController
class AccountController {

    private static final Logger LOG = LoggerFactory.getLogger(AccountController.class);

    @GetMapping("/accounts/{accountId}")
    Account account(@PathVariable("accountId") String accountId) {
        LOG.info("Account queried");
        return new Account(accountId, "ACTIVE");
    }

    /** Dados fictícios: situação fixa, sem titular. */
    record Account(String accountId, String status) {
    }
}
