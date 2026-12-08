package io.github.fcamargosribeiro.samples.account;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;

/**
 * Serviço interno de exemplo com dados fictícios de conta. Só a dependência do starter: nenhum código de
 * correlação.
 * <p>
 * A configuração fica em {@code account-service.properties}, e não em {@code application.properties}, para não
 * colidir com a do {@code payment-service} quando os dois sobem na mesma JVM, como no teste de componente do
 * exemplo.
 */
@SpringBootApplication
public class AccountServiceApplication {

    /** Nome do arquivo de configuração do exemplo, sem a extensão. */
    public static final String CONFIG_NAME = "account-service";

    public static void main(String[] args) {
        new SpringApplicationBuilder(AccountServiceApplication.class)
                .properties("spring.config.name=" + CONFIG_NAME)
                .run(args);
    }
}
