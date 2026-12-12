package io.github.fcamargosribeiro.observability.integration.restclient;

import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import io.github.fcamargosribeiro.observability.propagation.api.FieldPropagation;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;

/**
 * O interceptor único de saída (ADR-0009): leva o Correlation ID do escopo ativo no header de correlação de cada
 * chamada e, numa origem da allowlist, os campos de contexto com header de saída (SPEC-004, ADR-0012). Lê o contexto de
 * execução a cada chamada e não emite logs.
 */
final class CorrelationPropagationInterceptor implements ClientHttpRequestInterceptor {

    private final String header;

    private final FieldPropagation fieldPropagation;

    CorrelationPropagationInterceptor(String header, FieldPropagation fieldPropagation) {
        this.header = header;
        this.fieldPropagation = fieldPropagation;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        ExecutionContext context = ExecutionContext.current();
        HttpHeaders headers = request.getHeaders();
        // Header definido pela aplicação prevalece, inclusive vazio; HttpHeaders não distingue caixa.
        if (!headers.containsHeader(header)) {
            context.correlationId().ifPresent(id -> headers.set(header, id));
        }
        fieldPropagation.headersFor(context, request.getURI()).forEach((name, value) -> {
            if (!headers.containsHeader(name)) {
                headers.set(name, value);
            }
        });
        return execution.execute(request, body);
    }
}
