package io.github.fcamargosribeiro.observability.componenttest;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

import java.util.UUID;

/**
 * Segurança da aplicação de teste, como numa aplicação real: só {@code /secured/**} é protegido, e o resto fica
 * livre para os demais testes de componente (CA-09).
 * <p>
 * Vale de propósito para toda a suíte: com o Spring Security no classpath, um contexto sem esta cadeia receberia a
 * cadeia padrão do Boot, que exige autenticação em todo endpoint. Assim todos os testes de componente rodam atrás
 * de uma cadeia real de segurança, e o tracing da suíte também fica ativo (CA-16), como numa aplicação que usa os
 * dois.
 */
@Configuration(proxyBeanMethods = false)
class ComponentTestSecurityConfiguration {

    static final String USER = "user";
    /** Gerada a cada execução, para não gravar uma senha em arquivo (AGENTS.md, regra 5). */
    static final String PASSWORD = UUID.randomUUID().toString();

    @Bean
    SecurityFilterChain componentTestSecurity(HttpSecurity http) throws Exception {
        return http
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/secured/admin").hasRole("ADMIN")
                        .requestMatchers("/secured/**").authenticated()
                        .anyRequest().permitAll())
                .httpBasic(Customizer.withDefaults())
                .build();
    }

    @Bean
    UserDetailsService componentTestUsers() {
        return new InMemoryUserDetailsManager(
                User.withUsername(USER).password("{noop}" + PASSWORD).roles("USER").build());
    }
}
