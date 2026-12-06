package io.github.fcamargosribeiro.observability.componenttest;

import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Aplicação mínima da suíte de componente. Fica fora dos pacotes do starter para que ele seja
 * carregado só pela auto-configuração, como numa aplicação real.
 */
@SpringBootApplication
class ComponentTestApplication {
}
