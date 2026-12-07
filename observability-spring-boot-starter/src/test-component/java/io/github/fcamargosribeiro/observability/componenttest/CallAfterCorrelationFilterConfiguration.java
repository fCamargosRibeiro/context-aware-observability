package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.componenttest.ObservationProbeConfiguration.AfterCorrelationFilter;
import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.RecordingReceiver;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.web.client.RestClient;

/**
 * Fixture do CA-05 da SPEC-002: depois que o filtro de correlação fechou o escopo da requisição, ainda dentro do
 * span HTTP de entrada, faz uma chamada ao destinatário pelo {@code RestClient} do builder auto-configurado. O
 * identificador da chamada vem do parâmetro {@code call} da requisição de entrada; sem ele, nenhuma chamada é feita.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import({ObservationProbeConfiguration.class, OutboundReceiverConfiguration.class})
class CallAfterCorrelationFilterConfiguration {

    @Bean
    AfterCorrelationFilter outboundCallAfterCorrelationFilter(RestClient.Builder restClientBuilder,
                                                              RecordingReceiver receiver) {
        RestClient client = restClientBuilder.build();
        return request -> {
            String callId = request.getParameter("call");
            if (callId != null) {
                client.get().uri(receiver.uriFor(callId)).retrieve().toBodilessEntity();
            }
        };
    }
}
