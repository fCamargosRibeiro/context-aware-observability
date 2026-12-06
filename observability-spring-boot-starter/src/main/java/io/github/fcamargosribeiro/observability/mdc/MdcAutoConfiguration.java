package io.github.fcamargosribeiro.observability.mdc;

import io.github.fcamargosribeiro.observability.context.api.ContextActivationListener;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Expõe a projeção no MDC como {@link ContextActivationListener}, um tipo do {@code api} do core, para que as
 * integrações a usem sem depender das classes internas deste componente.
 * Pública apenas porque o Spring exige; não faz parte da API suportada.
 */
@AutoConfiguration
public class MdcAutoConfiguration {

    /** O nome do bean é o contrato com as integrações, que o injetam por {@code @Qualifier}. */
    @Bean
    ContextActivationListener contextAwareMdcProjection() {
        return new MdcProjection();
    }
}
