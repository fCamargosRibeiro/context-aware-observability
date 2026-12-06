package io.github.fcamargosribeiro.observability.integration.webmvc;

import io.github.fcamargosribeiro.observability.autoconfigure.api.ContextAwareProperties;
import io.github.fcamargosribeiro.observability.context.api.ContextActivationListener;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolver;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;

/**
 * Registra o filtro de correlação em aplicações web servlet.
 * Pública apenas porque o Spring exige; não faz parte da API suportada.
 */
@AutoConfiguration(afterName = "io.github.fcamargosribeiro.observability.mdc.MdcAutoConfiguration")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(ContextAwareProperties.class)
public class WebMvcCorrelationAutoConfiguration {

    /**
     * Depois da observação HTTP do Micrometer ({@code HIGHEST_PRECEDENCE + 1}) e antes do Spring Security.
     */
    static final int FILTER_ORDER = Ordered.HIGHEST_PRECEDENCE + 2;

    @Bean
    FilterRegistrationBean<CorrelationFilter> contextAwareCorrelationFilter(
            ContextAwareProperties properties,
            // Pelo nome: ContextActivationListener é público, e a aplicação pode declarar os seus próprios beans.
            @Qualifier("contextAwareMdcProjection") ContextActivationListener projection) {
        var correlation = properties.correlation();
        var filter = new CorrelationFilter(new CorrelationIdResolver(), projection,
                correlation.returnInResponse(), correlation.trustInbound());
        var registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(FILTER_ORDER);
        // ERROR: o encaminhamento para a página de erro mantém o ID da requisição (CA-25). ASYNC fica fora (feature 5).
        registration.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ERROR);
        return registration;
    }
}
