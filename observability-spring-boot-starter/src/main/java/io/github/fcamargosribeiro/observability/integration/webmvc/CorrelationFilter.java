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
import jakarta.servlet.ServletRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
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

    /**
     * O contexto da requisição, com o Correlation ID e os campos de header e de body: o despacho {@code ERROR} o
     * reabre sem nova extração, validação nem diagnóstico (RF-11, ADR-0011). Só guarda valores já tratados pela
     * política do campo; com {@code ALLOW}, é o valor recebido.
     */
    private static final String REQUEST_CONTEXT_ATTRIBUTE = CorrelationFilter.class.getName() + ".REQUEST_CONTEXT";

    /**
     * Presente só enquanto este filtro mantém o escopo da requisição aberto. O contexto guardado continua na
     * requisição depois que o filtro retorna, e um despacho {@code ASYNC}, em que o filtro não roda, o encontraria.
     */
    private static final String WITHIN_SCOPE_ATTRIBUTE = CorrelationFilter.class.getName() + ".WITHIN_SCOPE";

    /**
     * O contexto da requisição, ou {@code null} se o escopo da requisição não está aberto em volta de quem pergunta.
     * Não depende do contexto atual, que a aplicação pode ter trocado por um escopo próprio.
     */
    static ExecutionContext requestContext(ServletRequest request) {
        if (request.getAttribute(WITHIN_SCOPE_ATTRIBUTE) == null) {
            return null;
        }
        return request.getAttribute(REQUEST_CONTEXT_ATTRIBUTE) instanceof ExecutionContext context ? context : null;
    }

    /** Guarda o contexto da requisição com os campos do body, para o despacho {@code ERROR} (RF-11). */
    static void rememberRequestContext(ServletRequest request, ExecutionContext context) {
        request.setAttribute(REQUEST_CONTEXT_ATTRIBUTE, context);
    }

    /** Motivo do DEBUG de um header de campo repetido; os demais vêm de {@code FieldRejectionReason}. */
    private static final String REPEATED = "REPEATED";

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
        try {
            request.setAttribute(WITHIN_SCOPE_ATTRIBUTE, Boolean.TRUE);
            filterWithinScope(request, response, chain);
        } finally {
            request.removeAttribute(WITHIN_SCOPE_ATTRIBUTE);
        }
    }

    private void filterWithinScope(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        ExecutionContext original = request.getAttribute(REQUEST_CONTEXT_ATTRIBUTE) instanceof ExecutionContext saved
                ? saved : null;
        if (request.getDispatcherType() == DispatcherType.ERROR && original != null) {
            // O contexto da requisição original, com os campos: sem resolver nem extrair de novo, sem novo diagnóstico.
            String resolvedId = original.correlationId().orElseThrow();
            try (ContextScope scope = original.open(projection)) {
                // Repõe o header se algo o limpou antes do erro (ex.: response.reset()); o da aplicação prevalece.
                if (returnInResponse && !response.isCommitted() && !response.containsHeader(header)) {
                    response.setHeader(header, resolvedId);
                }
                chain.doFilter(request, response);
            }
            return;
        }
        CorrelationIdResolution resolution = resolver.resolve(receivedValues(request), trustInbound);
        String correlationId = resolution.correlationId();

        List<OmittedField> omitted = new ArrayList<>();
        ExecutionContext context =
                withHeaderFields(ExecutionContext.empty().withCorrelationId(correlationId), request, omitted);
        rememberRequestContext(request, context);
        try (ContextScope scope = context.open(projection)) {
            // Depois da projeção no MDC, para os diagnósticos saírem com o novo ID. Nunca registram o valor recebido.
            resolution.rejectionReason().ifPresent(reason ->
                    LOG.debug("Inbound correlation ID rejected ({}); a new one was generated", reason));
            omitted.forEach(field ->
                    LOG.debug("Context field {} omitted ({})", field.name(), field.reason()));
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
    private ExecutionContext withHeaderFields(ExecutionContext context, HttpServletRequest request,
                                              List<OmittedField> omitted) {
        ExecutionContext withFields = context;
        for (Map.Entry<String, HeaderField> field : headerFields.entrySet()) {
            // DROP: o campo não é extraído nem diagnosticado, nem com o header repetido (RF-04, F3.9).
            if (field.getValue().policy() == FieldPolicy.DROP) {
                continue;
            }
            String name = field.getKey();
            List<String> received = valuesOf(request, field.getValue().header());
            if (received.isEmpty()) {
                continue;
            }
            // Como no ADR-0005: mais de uma linha, ou uma linha com vírgula (linhas que um intermediário juntou,
            // RFC 9110 §5.3), é header repetido, verificado antes do conteúdo (RF-03).
            String first = received.getFirst();
            if (received.size() > 1 || first.indexOf(',') >= 0) {
                omitted.add(new OmittedField(name, REPEATED));
                continue;
            }
            switch (protector.protect(field.getValue().policy(), first)) {
                case FieldProtection.Protected(var value) -> withFields = withFields.withField(name, value);
                case FieldProtection.Rejected(var reason) -> omitted.add(new OmittedField(name, reason.name()));
                case FieldProtection.Absent() -> {
                    // Vazio ou só espaços: nada a registrar nem a diagnosticar.
                }
            }
        }
        return withFields;
    }

    /** Um campo omitido e o motivo, para o DEBUG (RF-09). Nunca guarda o valor recebido. */
    private record OmittedField(String name, String reason) {
    }

    /** A Servlet API permite {@code getHeaders} devolver {@code null} quando o contêiner nega acesso aos headers. */
    private List<String> receivedValues(HttpServletRequest request) {
        return valuesOf(request, header);
    }

    private static List<String> valuesOf(HttpServletRequest request, String headerName) {
        Enumeration<String> values = request.getHeaders(headerName);
        return values == null ? List.of() : Collections.list(values);
    }
}
