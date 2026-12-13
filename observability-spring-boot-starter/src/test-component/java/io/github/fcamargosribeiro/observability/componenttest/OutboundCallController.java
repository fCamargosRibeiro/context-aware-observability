package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.componenttest.OutboundReceiverConfiguration.RecordingReceiver;
import io.github.fcamargosribeiro.observability.context.api.ContextScope;
import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import io.github.fcamargosribeiro.observability.extraction.api.ContextField;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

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
    private final RestClient withAppInterceptorSettingTheHeader;
    private final RestClient withAppInterceptorAddingTheHeader;

    private final RecordingReceiver receiver;

    /** Só existe nos contextos que importam {@link ConcurrencyBarrierConfiguration} (CA-10). */
    private final ObjectProvider<CyclicBarrier> concurrencyBarrier;

    OutboundCallController(RestClient.Builder restClientBuilder, RecordingReceiver receiver,
                           ObjectProvider<CyclicBarrier> concurrencyBarrier) {
        this.restClient = restClientBuilder.build();
        // O builder injetado já recebeu o customizador do starter; os interceptores da aplicação vêm depois.
        this.withAppInterceptorSettingTheHeader = restClientBuilder.clone()
                .requestInterceptor((request, body, execution) -> {
                    request.getHeaders().set("X-Correlation-Id", "B");
                    return execution.execute(request, body);
                }).build();
        this.withAppInterceptorAddingTheHeader = restClientBuilder.clone()
                .requestInterceptor((request, body, execution) -> {
                    request.getHeaders().add("X-Correlation-Id", "B");
                    return execution.execute(request, body);
                }).build();
        this.receiver = receiver;
        this.concurrencyBarrier = concurrencyBarrier;
    }

    /** Registra um evento e faz uma chamada ao destinatário. */
    @GetMapping("/probe/outbound")
    void outbound(@RequestParam("call") String callId) {
        LOG.info("outbound call");
        restClient.get().uri(receiver.uriFor(callId)).retrieve().toBodilessEntity();
    }

    /** Faz uma chamada ao mesmo destinatário por outra origem, {@code localhost} (CA-05 da SPEC-004). */
    @GetMapping("/probe/outbound/other-origin")
    void outboundToOtherOrigin(@RequestParam("call") String callId) {
        LOG.info("outbound call to another origin");
        restClient.get().uri(receiver.uriViaLocalhostFor(callId)).retrieve().toBodilessEntity();
    }

    /**
     * Faz uma chamada ao mesmo destinatário por outra origem, {@code localhost}, definindo o header {@code headerName}
     * como {@code value} (CA-06 da SPEC-004).
     */
    @GetMapping("/probe/outbound/other-origin/explicit-header")
    void outboundToOtherOriginWithHeader(@RequestParam("call") String callId,
                                         @RequestParam("headerName") String headerName,
                                         @RequestParam("value") String value) {
        LOG.info("outbound call to another origin with an explicit header");
        restClient.get().uri(receiver.uriViaLocalhostFor(callId)).header(headerName, value).retrieve()
                .toBodilessEntity();
    }

    /** Body de prova com um campo de body (CA-19 da SPEC-003). */
    record OutboundBody(@ContextField("end-to-end-id") String endToEndId) {
    }

    /** Lê o body, registra um evento e faz uma chamada ao destinatário (CA-19 da SPEC-003). */
    @PostMapping("/probe/outbound/body")
    void outboundWithBody(@RequestParam("call") String callId, @RequestBody OutboundBody body) {
        LOG.info("outbound call with body");
        restClient.get().uri(receiver.uriFor(callId)).retrieve().toBodilessEntity();
    }

    /**
     * Faz uma chamada definindo o header {@code headerName} como {@code value} e outra sem defini-lo, com um evento
     * antes, entre e depois. Devolve o Correlation ID lido pela API do core no fim.
     */
    @GetMapping("/probe/outbound/explicit-header")
    String explicitHeader(@RequestParam("call") String callId, @RequestParam("headerName") String headerName,
                          @RequestParam("value") String value) {
        LOG.info("before outbound calls");
        restClient.get().uri(receiver.uriFor(callId)).header(headerName, value).retrieve().toBodilessEntity();
        LOG.info("between outbound calls");
        restClient.get().uri(receiver.uriFor(callId)).retrieve().toBodilessEntity();
        LOG.info("after outbound calls");
        return ExecutionContext.current().correlationId().orElse("");
    }

    /**
     * Faz uma chamada antes de abrir pela API do core um escopo aninhado com o ID {@code B}, outra dentro dele e uma
     * terceira depois de fechá-lo. Com {@code fail=true}, o código dentro de {@code B} lança uma exceção, capturada
     * fora do escopo antes da terceira chamada.
     */
    @GetMapping("/probe/outbound/nested")
    void nested(@RequestParam("call") String callId, @RequestParam("fail") boolean fail) {
        restClient.get().uri(receiver.uriFor(callId)).retrieve().toBodilessEntity();
        try (ContextScope scope = ExecutionContext.current().withCorrelationId("B").open()) {
            restClient.get().uri(receiver.uriFor(callId)).retrieve().toBodilessEntity();
            if (fail) {
                throw new IllegalStateException("falha planejada dentro do escopo aninhado");
            }
        } catch (IllegalStateException expected) {
            LOG.info("nested scope failed as planned");
        }
        restClient.get().uri(receiver.uriFor(callId)).retrieve().toBodilessEntity();
    }

    /** Espera na barreira até todas as requisições concorrentes estarem aqui e então faz uma chamada (CA-10). */
    @GetMapping("/probe/outbound/concurrent")
    void concurrent(@RequestParam("call") String callId) throws Exception {
        concurrencyBarrier.getObject().await(10, TimeUnit.SECONDS);
        restClient.get().uri(receiver.uriFor(callId)).retrieve().toBodilessEntity();
    }

    /**
     * Faz uma chamada por um cliente em que a aplicação registrou um interceptor próprio, depois do do starter, que
     * grava {@code B} no header de correlação com {@code set} ou com {@code add} (CA-17).
     */
    @GetMapping("/probe/outbound/app-interceptor")
    void appInterceptor(@RequestParam("call") String callId, @RequestParam("mode") String mode) {
        RestClient client = switch (mode) {
            case "set" -> withAppInterceptorSettingTheHeader;
            case "add" -> withAppInterceptorAddingTheHeader;
            default -> throw new IllegalArgumentException("modo desconhecido: " + mode);
        };
        client.get().uri(receiver.uriFor(callId)).retrieve().toBodilessEntity();
    }

    /**
     * Tenta abrir pela API do core um escopo com um ID que tem CR/LF e, dentro dele, fazer uma chamada (CA-18 da
     * SPEC-002). A exceção da montagem do contexto não é tratada aqui.
     */
    @GetMapping("/probe/outbound/invalid-scope")
    void invalidScope(@RequestParam("call") String callId) {
        try (ContextScope scope = ExecutionContext.empty().withCorrelationId("job-1\r\nforjado").open()) {
            restClient.get().uri(receiver.uriFor(callId)).retrieve().toBodilessEntity();
        }
    }
}
