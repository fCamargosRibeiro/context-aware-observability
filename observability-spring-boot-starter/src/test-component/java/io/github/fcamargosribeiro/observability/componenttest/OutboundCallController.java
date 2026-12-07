package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.RecordingReceiver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

/**
 * Endpoint que faz chamadas de saída como uma aplicação comum: pelo {@link RestClient} criado a partir do
 * {@link RestClient.Builder} auto-configurado, sem nenhum código de correlação.
 * <p>
 * {@link TestComponent} tira o controller da varredura da aplicação de teste: ele só existe nos contextos que
 * importam {@link OutboundReceiverConfiguration}.
 */
@TestComponent
@RestController
class OutboundCallController {

    static final Logger LOG = LoggerFactory.getLogger(OutboundCallController.class);

    private final RestClient restClient;

    private final RecordingReceiver receiver;

    OutboundCallController(RestClient.Builder restClientBuilder, RecordingReceiver receiver) {
        this.restClient = restClientBuilder.build();
        this.receiver = receiver;
    }

    /** Registra um evento e faz uma chamada ao destinatário. */
    @GetMapping("/probe/outbound")
    void outbound(@RequestParam("call") String callId) {
        LOG.info("outbound call");
        restClient.get().uri(receiver.uriFor(callId)).retrieve().toBodilessEntity();
    }
}
