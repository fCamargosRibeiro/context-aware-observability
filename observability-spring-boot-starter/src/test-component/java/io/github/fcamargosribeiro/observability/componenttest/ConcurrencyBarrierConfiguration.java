package io.github.fcamargosribeiro.observability.componenttest;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import java.util.concurrent.CyclicBarrier;

/** Barreira do CA-15: o endpoint concorrente só segue quando todas as requisições estão dentro dele. */
@TestConfiguration(proxyBeanMethods = false)
class ConcurrencyBarrierConfiguration {

    static final int CONCURRENT_REQUESTS = 8;

    @Bean
    CyclicBarrier concurrencyBarrier() {
        return new CyclicBarrier(CONCURRENT_REQUESTS);
    }
}
