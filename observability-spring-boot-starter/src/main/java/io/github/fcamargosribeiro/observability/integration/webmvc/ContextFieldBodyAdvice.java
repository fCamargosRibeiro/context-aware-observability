package io.github.fcamargosribeiro.observability.integration.webmvc;

import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import io.github.fcamargosribeiro.observability.extraction.api.ComponentIssue;
import io.github.fcamargosribeiro.observability.extraction.api.ContextFieldReader;
import io.github.fcamargosribeiro.observability.extraction.api.ContextFieldReading;
import io.github.fcamargosribeiro.observability.security.api.FieldPolicy;
import io.github.fcamargosribeiro.observability.security.api.FieldProtection;
import io.github.fcamargosribeiro.observability.security.api.FieldProtector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Leva os campos de body da SPEC-003 ao contexto depois da leitura de um {@code @RequestBody} record (ADR-0003).
 * <p>
 * Abre um escopo aninhado no escopo da requisição, com o contexto atual mais os campos do body, e não o fecha: o
 * fechamento do escopo do filtro de correlação o encerra (ADR-0010). Os listeners do escopo da requisição valem para
 * o aninhado, então o MDC passa a trazer os campos do body. Sem o escopo da requisição, reconhecido pela marca que o
 * filtro de correlação mantém na requisição só enquanto o escopo está aberto, nada é extraído. Nenhuma situação falha a requisição: cada campo omitido
 * gera um DEBUG com o nome e o motivo, nunca o valor (RF-09).
 */
@ControllerAdvice
final class ContextFieldBodyAdvice extends RequestBodyAdviceAdapter {

    private static final Logger LOG = LoggerFactory.getLogger(ContextFieldBodyAdvice.class);

    private final ContextFieldReader reader;
    private final Map<String, FieldPolicy> bodyFields;
    private final FieldProtector protector;

    /**
     * @param bodyFields    a política de cada campo declarado sem {@code header}
     * @param headerFields  os nomes dos campos declarados com {@code header}
     * @param droppedFields os nomes dos campos com a política {@code DROP}, de body ou de header
     */
    ContextFieldBodyAdvice(Map<String, FieldPolicy> bodyFields, Set<String> headerFields, Set<String> droppedFields,
                           FieldProtector protector) {
        this.reader = new ContextFieldReader(bodyFields.keySet(), headerFields, droppedFields);
        this.bodyFields = Map.copyOf(bodyFields);
        this.protector = protector;
    }

    @Override
    public boolean supports(MethodParameter parameter, Type targetType,
                            Class<? extends HttpMessageConverter<?>> converterType) {
        return parameter.getParameterType().isRecord();
    }

    @Override
    public Object afterBodyRead(Object body, HttpInputMessage inputMessage, MethodParameter parameter,
                                Type targetType, Class<? extends HttpMessageConverter<?>> converterType) {
        // Sem o escopo da requisição em volta, ninguém fecharia o do body, que ficaria na thread depois da requisição
        // (ADR-0010). O contexto atual não serve de prova: a aplicação pode ter aberto um escopo próprio.
        if (!(body instanceof Record record)
                // O inputMessage chega embrulhado pelo Spring MVC; a requisição vem da thread, pelo DispatcherServlet.
                || !(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return body;
        }
        HttpServletRequest request = attributes.getRequest();
        // O do filtro, e não o atual: o despacho ERROR reabre a requisição, não um escopo próprio da aplicação (RF-11).
        ExecutionContext requestContext = CorrelationFilter.requestContext(request);
        if (requestContext == null) {
            return body;
        }
        ExecutionContext withFields = ExecutionContext.current();
        ContextFieldReading reading = reader.read(record);
        List<OmittedField> omitted = new ArrayList<>();
        for (Map.Entry<String, String> field : reading.values().entrySet()) {
            String name = field.getKey();
            switch (protector.protect(bodyFields.get(name), field.getValue())) {
                case FieldProtection.Protected(var value) -> {
                    withFields = withFields.withField(name, value);
                    requestContext = requestContext.withField(name, value);
                }
                case FieldProtection.Rejected(var reason) -> omitted.add(new OmittedField(name, reason.name()));
                case FieldProtection.Absent() -> { }
            }
        }
        CorrelationFilter.rememberRequestContext(request, requestContext);
        // Sem fechar: o escopo da requisição encerra este (ADR-0010).
        withFields.open();
        // Depois da abertura, para o DEBUG trazer o Correlation ID e os campos válidos (CA-08).
        for (ComponentIssue issue : reading.issues()) {
            LOG.debug("Context field components {} ignored ({})", String.join(", ", issue.components()),
                    issue.reason());
        }
        omitted.forEach(field -> LOG.debug("Context field {} omitted ({})", field.name(), field.reason()));
        return body;
    }

    private record OmittedField(String name, String reason) {
    }
}
