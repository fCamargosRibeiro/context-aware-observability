package io.github.fcamargosribeiro.observability.integration.webmvc;

import io.github.fcamargosribeiro.observability.context.api.ContextActivationListener;
import io.github.fcamargosribeiro.observability.context.api.ContextScope;
import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolution;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

/**
 * Filtro de entrada: resolve o Correlation ID, abre o escopo de contexto com o listener de projeção (o adaptador
 * {@code mdc}) e grava o header de resposta antes da cadeia. Ao sair, o fechamento do escopo restaura o contexto e
 * a projeção anteriores (ADR-0001, ADR-0010).
 * Não roda de novo no async dispatch (padrão do {@link OncePerRequestFilter}).
 */
class CorrelationFilter extends OncePerRequestFilter {

    static final String HEADER = "X-Correlation-Id";

    private static final Logger LOG = LoggerFactory.getLogger(CorrelationFilter.class);

    private final CorrelationIdResolver resolver;
    private final ContextActivationListener projection;
    private final boolean returnInResponse;
    private final boolean trustInbound;

    CorrelationFilter(CorrelationIdResolver resolver, ContextActivationListener projection,
                      boolean returnInResponse, boolean trustInbound) {
        this.resolver = resolver;
        this.projection = projection;
        this.returnInResponse = returnInResponse;
        this.trustInbound = trustInbound;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        CorrelationIdResolution resolution = resolver.resolve(receivedValues(request), trustInbound);
        String correlationId = resolution.correlationId();

        try (ContextScope scope = ExecutionContext.empty().withCorrelationId(correlationId).open(projection)) {
            // Depois da projeção no MDC, para o diagnóstico sair com o novo ID. Nunca registra o valor recebido.
            resolution.rejectionReason().ifPresent(reason ->
                    LOG.debug("Inbound correlation ID rejected ({}); a new one was generated", reason));
            if (returnInResponse) {
                response.setHeader(HEADER, correlationId);
            }
            chain.doFilter(request, response);
        }
    }

    /** A Servlet API permite {@code getHeaders} devolver {@code null} quando o contêiner nega acesso aos headers. */
    private static List<String> receivedValues(HttpServletRequest request) {
        Enumeration<String> values = request.getHeaders(HEADER);
        return values == null ? List.of() : Collections.list(values);
    }
}
