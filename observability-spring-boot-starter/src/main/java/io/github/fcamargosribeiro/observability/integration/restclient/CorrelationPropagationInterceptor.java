package io.github.fcamargosribeiro.observability.integration.restclient;

import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;

/**
 * Leva o Correlation ID do escopo ativo no header de correlação de cada chamada de saída (ADR-0009).
 * Lê o contexto de execução a cada chamada e não emite logs.
 */
final class CorrelationPropagationInterceptor implements ClientHttpRequestInterceptor {

    private final String header;

    CorrelationPropagationInterceptor(String header) {
        this.header = header;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        // Header definido pela aplicação prevalece, inclusive vazio; HttpHeaders não distingue caixa.
        if (!request.getHeaders().containsHeader(header)) {
            ExecutionContext.current().correlationId().ifPresent(id -> request.getHeaders().set(header, id));
        }
        return execution.execute(request, body);
    }
}
