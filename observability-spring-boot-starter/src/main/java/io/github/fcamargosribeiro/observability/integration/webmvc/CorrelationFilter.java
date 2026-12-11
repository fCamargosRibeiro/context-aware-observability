package io.github.fcamargosribeiro.observability.integration.webmvc;

import io.github.fcamargosribeiro.observability.context.api.ContextActivationListener;
import io.github.fcamargosribeiro.observability.context.api.ContextScope;
import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolution;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolver;
import io.github.fcamargosribeiro.observability.security.api.FieldPolicy;
import io.github.fcamargosribeiro.observability.security.api.FieldProtection;
import io.github.fcamargosribeiro.observability.security.api.FieldProtector;
import jakarta.servlet.DispatcherType;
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
import java.util.Map;

/**
 * Filtro de entrada: resolve o Correlation ID, abre o escopo de contexto com o listener de projeção (o adaptador
 * {@code mdc}) e grava o header de resposta antes da cadeia. Ao sair, o fechamento do escopo restaura o contexto e
 * a projeção anteriores (ADR-0001, ADR-0010).
 * Não roda de novo no async dispatch (padrão do {@link OncePerRequestFilter}).
 */
class CorrelationFilter extends OncePerRequestFilter {

    private static final String RESOLVED_ID_ATTRIBUTE = CorrelationFilter.class.getName() + ".RESOLVED_ID";

    private static final Logger LOG = LoggerFactory.getLogger(CorrelationFilter.class);

    private final CorrelationIdResolver resolver;
    private final ContextActivationListener projection;
    private final String header;
    private final boolean returnInResponse;
    private final boolean trustInbound;
    private final Map<String, HeaderField> headerFields;
    private final FieldProtector protector;

    CorrelationFilter(CorrelationIdResolver resolver, ContextActivationListener projection, String header,
                      boolean returnInResponse, boolean trustInbound, Map<String, HeaderField> headerFields,
                      FieldProtector protector) {
        this.resolver = resolver;
        this.projection = projection;
        this.header = header;
        this.returnInResponse = returnInResponse;
        this.trustInbound = trustInbound;
        this.headerFields = Map.copyOf(headerFields);
        this.protector = protector;
    }

    /** Um campo de contexto lido de um header: o nome do header e a política do campo. */
    record HeaderField(String header, FieldPolicy policy) {
    }

    /** Atende também o encaminhamento do contêiner para a página de erro (CA-25). */
    @Override
    protected boolean shouldNotFilterErrorDispatch() {
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (request.getDispatcherType() == DispatcherType.ERROR
                && request.getAttribute(RESOLVED_ID_ATTRIBUTE) instanceof String resolvedId) {
            // Mesmo ID da requisição original: sem resolver de novo e sem novo diagnóstico.
            try (ContextScope scope = ExecutionContext.empty().withCorrelationId(resolvedId).open(projection)) {
                // Repõe o header se algo o limpou antes do erro (ex.: response.reset()); o da aplicação prevalece.
                if (returnInResponse && !response.isCommitted() && !response.containsHeader(header)) {
                    response.setHeader(header, resolvedId);
                }
                chain.doFilter(request, response);
            }
            return;
        }
        CorrelationIdResolution resolution = resolver.resolve(receivedValues(request), trustInbound);
        request.setAttribute(RESOLVED_ID_ATTRIBUTE, resolution.correlationId());
        String correlationId = resolution.correlationId();

        ExecutionContext context = withHeaderFields(ExecutionContext.empty().withCorrelationId(correlationId), request);
        try (ContextScope scope = context.open(projection)) {
            // Depois da projeção no MDC, para o diagnóstico sair com o novo ID. Nunca registra o valor recebido.
            resolution.rejectionReason().ifPresent(reason ->
                    LOG.debug("Inbound correlation ID rejected ({}); a new one was generated", reason));
            if (returnInResponse) {
                response.setHeader(header, correlationId);
            }
            chain.doFilter(request, response);
        }
    }

    /**
     * Acrescenta os campos de header declarados, já protegidos pela política (ADR-0011). Independe de
     * {@code trust-inbound}, que vale só para o Correlation ID (F3.24).
     */
    private ExecutionContext withHeaderFields(ExecutionContext context, HttpServletRequest request) {
        ExecutionContext withFields = context;
        for (Map.Entry<String, HeaderField> field : headerFields.entrySet()) {
            String received = request.getHeader(field.getValue().header());
            if (received != null
                    && protector.protect(field.getValue().policy(), received)
                    instanceof FieldProtection.Protected(var value)) {
                withFields = withFields.withField(field.getKey(), value);
            }
        }
        return withFields;
    }

    /** A Servlet API permite {@code getHeaders} devolver {@code null} quando o contêiner nega acesso aos headers. */
    private List<String> receivedValues(HttpServletRequest request) {
        Enumeration<String> values = request.getHeaders(header);
        return values == null ? List.of() : Collections.list(values);
    }
}
