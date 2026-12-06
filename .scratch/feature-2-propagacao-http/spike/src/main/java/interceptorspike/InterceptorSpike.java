package interceptorspike;

import com.sun.net.httpserver.HttpServer;
import io.micrometer.tracing.Baggage;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

@SpringBootApplication
public class InterceptorSpike {
    public static void main(String[] args) throws Exception {
        HttpServer receiver = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        receiver.createContext("/", exchange -> {
            try (exchange) {
                System.out.printf("WIRE %s X-Fluxo=%s X-Correlation-Id=%s baggage=%s X-Other=%s traceparent=%s%n",
                        exchange.getRequestURI().getPath(), exchange.getRequestHeaders().get("X-Fluxo"),
                        exchange.getRequestHeaders().get("X-Correlation-Id"), exchange.getRequestHeaders().get("baggage"),
                        exchange.getRequestHeaders().get("X-Other"), exchange.getRequestHeaders().get("traceparent"));
                exchange.sendResponseHeaders(204, -1);
            }
        });
        receiver.start();
        try {
            int port = receiver.getAddress().getPort();
            run(port, "X-Fluxo", "X-Other", true, true, List.of("custom"));
            collision(port, "X-Fluxo", "X-Other,X-Fluxo");
            collision(port, "X-Fluxo", "X-Other,x-fluxo");
            collision(port, null, "X-Other,x-correlation-id");
            run(port, null, "X-Other,x-correlation-id", false, true, List.of("disabled"));
            run(port, null, "X-Other", true, true,
                    List.of("restore", "w3c", "nested", "exception", "explicit", "job"));
            run(port, null, "X-Other", true, false, List.of("job-off"));
        } finally {
            receiver.stop(0);
        }
    }

    static final ThreadLocal<String> context = new ThreadLocal<>();
    static final String HEADER = "context-aware.correlation.header";
    static final String REMOTE = "management.tracing.baggage.remote-fields";

    @Bean
    @ConditionalOnProperty(name = "context-aware.propagation.enabled", matchIfMissing = true)
    RestClientCustomizer correlationCustomizer(Environment env) {
        String header = env.getProperty(HEADER, "X-Correlation-Id");
        ClientHttpRequestInterceptor interceptor = (request, body, execution) -> {
            String id = context.get();
            var headers = request.getHeaders();
            if (id != null && !headers.containsHeader(header)) headers.set(header, id);
            return execution.execute(request, body);
        };
        return builder -> builder.requestInterceptors(chain -> {
            chain.add(interceptor);
            System.out.println("INSTALL instances=" + chain.stream().filter(i -> i == interceptor).count());
        });
    }

    static void collision(int port, String field, String remote) throws Exception {
        try {
            run(port, field, remote, true, true, List.of());
            throw new IllegalStateException("Expected startup failure");
        } catch (ConfigCollision expected) {
            System.out.println("STARTUP rejected " + expected.getMessage());
        }
    }

    static class ConfigCollision extends IllegalStateException {
        ConfigCollision(String field) { super(HEADER + " conflicts with " + REMOTE + " for " + field); }
    }

    static void run(int receiverPort, String field, String remote, boolean enabled, boolean tracing,
                    List<String> cases) throws Exception {
        SpringApplication app = new SpringApplication(InterceptorSpike.class);
        app.addInitializers((ApplicationContextInitializer<ConfigurableApplicationContext>) context -> {
            var env = context.getEnvironment();
            String effective = env.getProperty(HEADER, "X-Correlation-Id");
            var fields = Binder.get(env).bind(REMOTE, Bindable.listOf(String.class)).orElse(List.of());
            System.out.printf("CONFIG header=%s remote=%s enabled=%s tracing=%s%n", effective, fields, enabled, tracing);
            if (env.getProperty("context-aware.propagation.enabled", Boolean.class, true)
                    && fields.stream().anyMatch(effective::equalsIgnoreCase)) throw new ConfigCollision(effective);
        });
        var props = new ArrayList<>(List.of("--server.address=127.0.0.1", "--server.port=0",
                "--context-aware.correlation.trust-inbound=false",
                "--spike.target=http://127.0.0.1:" + receiverPort, "--management.tracing.sampling.probability=1",
                "--spring.main.banner-mode=off", "--logging.level.root=WARN",
                "--logging.level.interceptorspike.Probe=INFO", "--logging.pattern.console=%msg corr=%X{correlationId}%n"));
        if (field != null) props.add("--" + HEADER + "=" + field);
        props.add("--" + REMOTE + "=" + remote);
        props.add("--context-aware.propagation.enabled=" + enabled);
        if (!tracing) props.add("--spring.autoconfigure.exclude="
                + "org.springframework.boot.micrometer.tracing.opentelemetry.autoconfigure.OpenTelemetryTracingAutoConfiguration");
        try (var ctx = app.run(props.toArray(String[]::new))) {
            var env = ctx.getEnvironment();
            System.out.println("STARTUP ok correlationCustomizer=" + ctx.containsBean("correlationCustomizer"));
            var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
            for (String name : cases) {
                if (name.startsWith("job")) {
                    ctx.getBean(Probe.class).job(name);
                    continue;
                }
                var url = URI.create("http://127.0.0.1:" + env.getRequiredProperty("local.server.port") + "/probe/" + name);
                var request = HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(15)).GET()
                        .header("traceparent", "00-11111111111111111111111111111111-2222222222222222-01");
                request.header("X-Other", "other-1");
                if (name.equals("restore") || name.equals("w3c")) request.header("X-Correlation-Id", "forjado");
                if (name.equals("w3c")) request.header("baggage", "X-Correlation-Id=forjado,independent=control");
                var response = client.send(request.build(), HttpResponse.BodyHandlers.discarding());
                if (response.statusCode() != 200) throw new IllegalStateException(name + " HTTP " + response.statusCode());
            }
        }
    }
}

@RestController
class Probe {
    private final Tracer tracer;
    private final RestClient client;
    private final String header;
    // The planned core API is not implemented. This fixture represents its synchronous scope.
    private final ThreadLocal<String> context = InterceptorSpike.context;

    Probe(ObjectProvider<Tracer> tracer, RestClient.Builder builder, Environment env) {
        this.tracer = tracer.getIfAvailable();
        this.client = builder.baseUrl(env.getRequiredProperty("spike.target")).build();
        this.header = env.getProperty(InterceptorSpike.HEADER, "X-Correlation-Id");
    }

    void scope(String id, Runnable work) {
        String previous = context.get();
        String previousMdc = MDC.get("correlationId");
        context.set(id);
        MDC.put("correlationId", id);
        try {
            work.run();
        } finally {
            if (previous == null) context.remove(); else context.set(previous);
            if (previousMdc == null) MDC.remove("correlationId"); else MDC.put("correlationId", previousMdc);
        }
    }

    void send(String step, String explicit) {
        inspect(step + "-send");
        var request = client.get().uri("/" + step);
        if (explicit != null) request.header(header, explicit);
        LoggerFactory.getLogger(Probe.class).info("EVENT {} context={}", step, context.get());
        request.retrieve().toBodilessEntity();
    }

    void inspect(String step) {
        Span span = tracer == null ? null : tracer.currentSpan();
        Baggage baggage = tracer == null ? null : tracer.getBaggage(header);
        System.out.printf("STATE %s trace=%s span=%s baggage=%s tracer=%s%n", step,
                span == null ? null : span.context().traceId(), span == null ? null : span.context().spanId(),
                baggage == null ? null : baggage.get(), tracer == null ? "absent" : tracer.getClass().getSimpleName());
        System.out.printf("OTEL %s baggage=%s%n", step, io.opentelemetry.api.baggage.Baggage.current().asMap());
    }

    @GetMapping("/probe/{name}")
    String handle(@PathVariable("name") String name) {
        switch (name) {
            case "custom", "disabled" -> scope("custom-1", () -> send(name, null));
            case "restore", "w3c" -> {
                inspect(name + "-before");
                scope(UUID.randomUUID().toString(), () -> send(name + "-inside", null));
                inspect(name + "-before-second");
                send(name + "-after", null);
            }
            case "nested", "exception" -> scope("A", () -> {
                send(name + "-1", null);
                try {
                    scope("B", () -> {
                        send(name + "-2", null);
                        if (name.equals("exception")) throw new PlannedException();
                    });
                } catch (PlannedException expected) {
                    System.out.println("CAUGHT planned exception from B");
                }
                send(name + "-3", null);
            });
            case "explicit" -> scope("A", () -> {
                send("explicit-1", "B");
                send("explicit-2", null);
            });
            default -> throw new IllegalArgumentException(name);
        }
        return "done";
    }

    void job(String name) {
        inspect(name + "-before");
        send(name + "-empty", null);
        inspect(name + "-before-scope");
        scope("job-1", () -> send(name + "-manual", null));
    }

    private static class PlannedException extends RuntimeException {}
}
