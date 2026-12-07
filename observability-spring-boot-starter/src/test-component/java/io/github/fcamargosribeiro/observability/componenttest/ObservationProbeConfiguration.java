package io.github.fcamargosribeiro.observability.componenttest;

import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.web.filter.ServerHttpObservationFilter;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Fixture do CA-16: o filtro real de observação HTTP, na ordem que o Boot usa ({@code HIGHEST_PRECEDENCE + 1}),
 * com a cadeia que ele delega envolvida. Antes de delegar ao filtro de correlação, lê os identificadores do span
 * ativo; no retorno, ainda dentro do span, emite o evento de verificação. Como é um
 * {@link ServerHttpObservationFilter}, a auto-configuração de observação do Boot não registra outro. Também reaproveitada
 * pelo CA-05 da SPEC-002, que faz uma chamada de saída nesse ponto pelo {@link AfterCorrelationFilter}.
 */
@TestConfiguration(proxyBeanMethods = false)
class ObservationProbeConfiguration {

    static final Logger LOG = LoggerFactory.getLogger(ObservationProbeConfiguration.class);

    @Bean
    ObservedSpan observedSpan() {
        return new ObservedSpan();
    }

    @Bean
    FilterRegistrationBean<ServerHttpObservationFilter> probingObservationFilter(
            ObservationRegistry registry, Tracer tracer, ObservedSpan observedSpan,
            ObjectProvider<AfterCorrelationFilter> afterCorrelationFilter) {
        var registration = new FilterRegistrationBean<ServerHttpObservationFilter>(
                new ProbingObservationFilter(registry, tracer, observedSpan, afterCorrelationFilter));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 1);
        // Como o registro do Boot (WebMvcObservationAutoConfiguration): REQUEST e ASYNC.
        registration.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ASYNC);
        return registration;
    }

    /**
     * Ação opcional executada depois que o filtro de correlação fechou o escopo da requisição, ainda dentro do span
     * HTTP (CA-05 da SPEC-002). Só existe nos contextos que declaram um bean deste tipo.
     */
    @FunctionalInterface
    interface AfterCorrelationFilter {
        void run(HttpServletRequest request);
    }

    /** {@code traceId} e {@code spanId} lidos do span ativo antes da entrada no filtro de correlação. */
    static final class ObservedSpan {

        private final AtomicReference<String> traceId = new AtomicReference<>();
        private final AtomicReference<String> spanId = new AtomicReference<>();

        String traceId() {
            return traceId.get();
        }

        String spanId() {
            return spanId.get();
        }
    }

    private static final class ProbingObservationFilter extends ServerHttpObservationFilter {

        private final Tracer tracer;
        private final ObservedSpan observedSpan;
        private final ObjectProvider<AfterCorrelationFilter> afterCorrelationFilter;

        ProbingObservationFilter(ObservationRegistry registry, Tracer tracer, ObservedSpan observedSpan,
                                 ObjectProvider<AfterCorrelationFilter> afterCorrelationFilter) {
            super(registry);
            this.tracer = tracer;
            this.observedSpan = observedSpan;
            this.afterCorrelationFilter = afterCorrelationFilter;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            super.doFilterInternal(request, response, (req, res) -> {
                // Sem span ativo, os IDs ficam nulos e o teste falha, em vez de comparar com os de outra requisição.
                Span span = tracer.currentSpan();
                observedSpan.traceId.set(span == null ? null : span.context().traceId());
                observedSpan.spanId.set(span == null ? null : span.context().spanId());
                chain.doFilter(req, res);
                LOG.info("after correlation filter, still inside the HTTP span");
                afterCorrelationFilter.ifAvailable(action -> action.run((HttpServletRequest) req));
            });
        }
    }
}
