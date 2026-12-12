package redirectspike;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.http.client.HttpRedirects;
import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Spike do ticket 01 da SPEC-004. Origem A responde 302 para a origem B (outra porta). Um interceptor grava
 * X-Spike-Field, como o starter fará com os campos. Para cada fábrica e cada modo, registra o que a aplicação recebe
 * e se B recebeu a requisição, com quais headers.
 */
@SpringBootApplication
public class RedirectSpike {

    record Hit(String path, String spikeField, String correlation) {
    }

    static final List<Hit> HITS_ON_B = new CopyOnWriteArrayList<>();

    public static void main(String[] args) throws Exception {
        HttpServer originB = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        originB.createContext("/", exchange -> {
            try (exchange) {
                HITS_ON_B.add(new Hit(exchange.getRequestURI().getPath(),
                        String.valueOf(exchange.getRequestHeaders().get("X-Spike-Field")),
                        String.valueOf(exchange.getRequestHeaders().get("X-Correlation-Id"))));
                exchange.sendResponseHeaders(204, -1);
            }
        });
        originB.start();
        int portB = originB.getAddress().getPort();

        HttpServer originA = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        originA.createContext("/", exchange -> {
            try (exchange) {
                exchange.getResponseHeaders().add("Location", "http://127.0.0.1:" + portB + "/landing");
                exchange.sendResponseHeaders(302, -1);
            }
        });
        originA.start();
        int portA = originA.getAddress().getPort();

        System.out.printf("ORIGINS A=http://127.0.0.1:%d B=http://127.0.0.1:%d java=%s%n", portA, portB,
                System.getProperty("java.version"));
        try {
            List<String> factories = List.of("default", "jdk", "http-components", "jetty", "reactor", "simple");
            for (String factory : factories) {
                for (String mode : List.of("baseline", "dont-follow", "dont-follow+app-factory")) {
                    run(factory, mode, portA);
                }
            }
            // Pergunta 5: a detecção do Boot com o classpath do exemplo, sem Apache, Jetty nem Reactor.
            ClassLoader withoutLibraries = new ClassLoader(RedirectSpike.class.getClassLoader()) {
                @Override
                protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                    if (name.startsWith("org.apache.hc.") || name.startsWith("org.eclipse.jetty.client.")
                            || name.startsWith("reactor.netty.")) {
                        throw new ClassNotFoundException(name);
                    }
                    return super.loadClass(name, resolve);
                }
            };
            System.out.println("DETECT with-all-libraries="
                    + ClientHttpRequestFactoryBuilder.detect().getClass().getSimpleName()
                    + " without-apache-jetty-reactor="
                    + ClientHttpRequestFactoryBuilder.detect(withoutLibraries).getClass().getSimpleName());
        } finally {
            originA.stop(0);
            originB.stop(0);
        }
        // As threads não-daemon do cliente Jetty mantêm a JVM viva.
        System.exit(0);
    }

    static void run(String factory, String mode, int portA) {
        HITS_ON_B.clear();
        List<String> args = new ArrayList<>();
        if (!factory.equals("default")) {
            args.add("--spring.http.clients.imperative.factory=" + factory);
        }
        args.add("--spike.dont-follow=" + mode.startsWith("dont-follow"));
        args.add("--spike.app-factory=" + mode.endsWith("app-factory"));
        args.add("--logging.level.root=WARN");
        args.add("--spring.main.banner-mode=off");
        SpringApplication app = new SpringApplication(RedirectSpike.class);
        app.setWebApplicationType(WebApplicationType.NONE);
        String outcome;
        String factoryClass = "?";
        try (ConfigurableApplicationContext context = app.run(args.toArray(String[]::new))) {
            RestClient.Builder builder = context.getBean(RestClient.Builder.class);
            Object used = requestFactoryOf(builder);
            RestClient client = builder.build();
            try {
                outcome = client.get().uri("http://127.0.0.1:" + portA + "/start")
                        .exchange((request, response) -> "status=" + response.getStatusCode().value()
                                + " location=" + response.getHeaders().getFirst("Location"));
            } catch (Exception failure) {
                outcome = "exception=" + failure.getClass().getSimpleName() + ": " + failure.getMessage();
            }
            factoryClass = used == null ? "null" : used.getClass().getSimpleName();
        } catch (Exception startup) {
            outcome = "startup-failed=" + startup.getClass().getSimpleName() + ": " + startup.getMessage();
        }
        System.out.printf("RESULT factory=%-15s mode=%-24s class=%-40s app-got[%s] B-hits=%s%n", factory, mode,
                factoryClass, outcome, HITS_ON_B);
    }

    /** O interceptor de teste, instalado sempre, grava um campo fictício como o starter fará. */
    @Bean
    RestClientCustomizer spikeFieldInterceptor() {
        return builder -> builder.requestInterceptor((request, body, execution) -> {
            request.getHeaders().set("X-Spike-Field", "valor-teste");
            request.getHeaders().set("X-Correlation-Id", "id-teste");
            return execution.execute(request, body);
        });
    }

    /**
     * Candidato a mecanismo do R7: troca a fábrica do builder auto-configurado por outra montada pelo mesmo
     * ClientHttpRequestFactoryBuilder e pelos mesmos HttpClientSettings do Boot, só com DONT_FOLLOW.
     */
    @Bean
    @Order(0)
    RestClientCustomizer spikeDontFollow(Environment environment,
            ObjectProvider<ClientHttpRequestFactoryBuilder<?>> factoryBuilder,
            ObjectProvider<HttpClientSettings> settings) {
        return builder -> {
            if (!environment.getProperty("spike.dont-follow", Boolean.class, false)) {
                return;
            }
            ClientHttpRequestFactoryBuilder<?> rfb = factoryBuilder.getIfAvailable(ClientHttpRequestFactoryBuilder::detect);
            HttpClientSettings base = settings.getIfAvailable(HttpClientSettings::defaults);
            builder.requestFactory(rfb.build(base.withRedirects(HttpRedirects.DONT_FOLLOW)));
        };
    }

    /** Pergunta 4: a aplicação define a própria fábrica depois da customização do starter. */
    @Bean
    @Order(1)
    RestClientCustomizer spikeApplicationFactory(Environment environment) {
        return builder -> {
            if (environment.getProperty("spike.app-factory", Boolean.class, false)) {
                // Uma fábrica da aplicação que segue redirecionamentos (o HttpClient padrão do JDK não segue).
                builder.requestFactory(new JdkClientHttpRequestFactory(java.net.http.HttpClient.newBuilder()
                        .followRedirects(java.net.http.HttpClient.Redirect.NORMAL).build()));
            }
        };
    }

    static Object requestFactoryOf(RestClient.Builder builder) {
        try {
            var field = builder.getClass().getDeclaredField("requestFactory");
            field.setAccessible(true);
            return field.get(builder);
        } catch (ReflectiveOperationException failure) {
            return "unreadable:" + failure.getMessage();
        }
    }
}
