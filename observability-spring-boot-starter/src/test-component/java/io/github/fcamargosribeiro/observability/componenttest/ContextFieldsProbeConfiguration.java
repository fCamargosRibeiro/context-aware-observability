package io.github.fcamargosribeiro.observability.componenttest;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Fixture da SPEC-003 (seam 1): o evento "antes do body" e o endpoint que lê os campos pela API do core.
 * <p>
 * O evento "antes do body" sai de um {@link HandlerInterceptor#preHandle}: roda depois de todos os filtros, inclusive
 * o de correlação, e antes de o Spring ler o {@code @RequestBody}. Importada só pelos testes da feature 3, para que
 * as suítes das SPECs 001 e 002 rodem como antes.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import(ContextFieldsProbeController.class)
class ContextFieldsProbeConfiguration {

    static final Logger BEFORE_BODY_LOG = LoggerFactory.getLogger(ContextFieldsProbeConfiguration.class);

    @Bean
    WebMvcConfigurer beforeBodyProbe() {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                                             Object handler) {
                        BEFORE_BODY_LOG.info("before body");
                        return true;
                    }
                });
            }
        };
    }
}
