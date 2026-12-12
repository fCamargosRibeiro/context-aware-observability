package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.RecordingReceiver;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistrar;

/**
 * Põe a origem do destinatário local, cuja porta é efêmera, em {@code context-aware.propagation.field-destinations}
 * quando {@code probe.receiver-in-field-destinations=true} (SPEC-004, seam 1). Sem a propriedade, a allowlist fica
 * como a configuração de teste a deixou.
 */
@TestConfiguration(proxyBeanMethods = false)
class ReceiverInFieldDestinationsConfiguration {

    @Bean
    DynamicPropertyRegistrar receiverInFieldDestinations(RecordingReceiver receiver, Environment environment) {
        return registry -> {
            if (environment.getProperty("probe.receiver-in-field-destinations", Boolean.class, false)) {
                registry.add("context-aware.propagation.field-destinations[0]", receiver::origin);
            }
        };
    }
}
