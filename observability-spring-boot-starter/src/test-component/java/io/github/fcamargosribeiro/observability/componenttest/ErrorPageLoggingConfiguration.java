package io.github.fcamargosribeiro.observability.componenttest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.error.ErrorAttributeOptions;
import org.springframework.boot.webmvc.error.DefaultErrorAttributes;
import org.springframework.boot.webmvc.error.ErrorAttributes;
import org.springframework.context.annotation.Bean;
import org.springframework.web.context.request.WebRequest;

import java.util.Map;

/**
 * Registra um evento enquanto o contêiner encaminha a requisição para a página de erro, como faria uma aplicação
 * que registra os erros que devolve.
 */
@TestConfiguration(proxyBeanMethods = false)
class ErrorPageLoggingConfiguration {

    static final Logger LOG = LoggerFactory.getLogger(ErrorPageLoggingConfiguration.class);

    @Bean
    ErrorAttributes loggingErrorAttributes() {
        return new DefaultErrorAttributes() {
            @Override
            public Map<String, Object> getErrorAttributes(WebRequest webRequest, ErrorAttributeOptions options) {
                LOG.info("rendering error page");
                return super.getErrorAttributes(webRequest, options);
            }
        };
    }
}
