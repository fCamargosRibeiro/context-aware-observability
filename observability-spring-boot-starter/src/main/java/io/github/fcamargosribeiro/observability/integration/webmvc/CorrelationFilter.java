package io.github.fcamargosribeiro.observability.integration.webmvc;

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
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

/**
 * Filtro de entrada: resolve o Correlation ID, abre o escopo de contexto, projeta o ID no MDC e grava o header
 * de resposta antes da cadeia. Ao sair, restaura o valor anterior da chave própria (ADR-0001).
 * Não roda de novo no async dispatch (padrão do {@link OncePerRequestFilter}).
 */
class CorrelationFilter extends OncePerRequestFilter {

    static final String HEADER = "X-Correlation-Id";
    static final String MDC_KEY = "correlationId";

    private static final Logger LOG = LoggerFactory.getLogger(CorrelationFilter.class);

    private final CorrelationIdResolver resolver;
    private final boolean returnInResponse;
    private final boolean trustInbound;

    CorrelationFilter(CorrelationIdResolver resolver, boolean returnInResponse, boolean trustInbound) {
        this.resolver = resolver;
        this.returnInResponse = returnInResponse;
        this.trustInbound = trustInbound;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        CorrelationIdResolution resolution = resolver.resolve(receivedValues(request), trustInbound);
        String correlationId = resolution.correlationId();

        String previousMdcValue = MDC.get(MDC_KEY);
        try (ContextScope scope = ExecutionContext.empty().withCorrelationId(correlationId).open()) {
            MDC.put(MDC_KEY, correlationId);
            // Depois da projeção no MDC, para o diagnóstico sair com o novo ID. Nunca registra o valor recebido.
            resolution.rejectionReason().ifPresent(reason ->
                    LOG.debug("Inbound correlation ID rejected ({}); a new one was generated", reason));
            if (returnInResponse) {
                response.setHeader(HEADER, correlationId);
            }
            chain.doFilter(request, response);
        } finally {
            if (previousMdcValue == null) {
                MDC.remove(MDC_KEY);
            } else {
                MDC.put(MDC_KEY, previousMdcValue);
            }
        }
    }

    /** A Servlet API permite {@code getHeaders} devolver {@code null} quando o contêiner nega acesso aos headers. */
    private static List<String> receivedValues(HttpServletRequest request) {
        Enumeration<String> values = request.getHeaders(HEADER);
        return values == null ? List.of() : Collections.list(values);
    }
}
