package spike;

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
import java.util.Map;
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
import org.springframework.core.env.MapPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

@SpringBootApplication
public class BaggageSpike {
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
            run(receiver.getAddress().getPort(), "X-Fluxo", false, List.of("auto"));
            run(receiver.getAddress().getPort(), "X-Fluxo", true, List.of("existing"));
            run(receiver.getAddress().getPort(), "X-Correlation-Id", false,
                    List.of("restore", "nested", "exception", "explicit", "job"));
        } finally {
            receiver.stop(0);
        }
    }

    static void run(int receiverPort, String field, boolean existing, List<String> cases) throws Exception {
        SpringApplication app = new SpringApplication(BaggageSpike.class);
        app.addInitializers((ApplicationContextInitializer<ConfigurableApplicationContext>) context -> {
            var env = context.getEnvironment();
            String key = "management.tracing.baggage.remote-fields";
            var fields = new ArrayList<>(Binder.get(env).bind(key, Bindable.listOf(String.class)).orElse(List.of()));
            String header = env.getRequiredProperty("context-aware.correlation.header");
            if (fields.stream().noneMatch(header::equalsIgnoreCase)) fields.add(header);
            env.getPropertySources().addFirst(new MapPropertySource("spike-remote-fields",
                    Map.of(key, String.join(",", fields))));
            System.out.println("CONFIG remote-fields=" + fields);
        });
        var props = new ArrayList<>(List.of("--server.address=127.0.0.1", "--server.port=0",
                "--context-aware.correlation.header=" + field, "--context-aware.correlation.trust-inbound=false",
                "--spike.target=http://127.0.0.1:" + receiverPort, "--management.tracing.sampling.probability=1",
                "--spring.main.banner-mode=off", "--logging.level.root=WARN",
                "--logging.level.spike=INFO", "--logging.pattern.console=%msg corr=%X{correlationId}%n"));
        if (existing) props.add("--management.tracing.baggage.remote-fields=X-Other,X-Fluxo");
        try (var ctx = app.run(props.toArray(String[]::new))) {
            var env = ctx.getEnvironment();
            var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
            for (String name : cases) {
                if (name.equals("job")) {
                    ctx.getBean(Probe.class).job();
                    continue;
                }
                var url = URI.create("http://127.0.0.1:" + env.getRequiredProperty("local.server.port") + "/probe/" + name);
                var request = HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(15)).GET()
                        .header("traceparent", "00-11111111111111111111111111111111-2222222222222222-01");
                if (name.equals("restore")) request.header(field, "forjado");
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
    private final ThreadLocal<String> context = new ThreadLocal<>();

    Probe(Tracer tracer, RestClient.Builder builder, Environment env) {
        this.tracer = tracer;
        this.client = builder.baseUrl(env.getRequiredProperty("spike.target")).build();
        this.header = env.getRequiredProperty("context-aware.correlation.header");
    }

    void scope(String id, Runnable work) {
        String previous = context.get();
        String previousMdc = MDC.get("correlationId");
        context.set(id);
        MDC.put("correlationId", id);
        try (var baggage = tracer.createBaggageInScope(header, id)) {
            work.run();
        } finally {
            if (previous == null) context.remove(); else context.set(previous);
            if (previousMdc == null) MDC.remove("correlationId"); else MDC.put("correlationId", previousMdc);
        }
    }

    void send(String step, String explicit) {
        var request = client.get().uri("/" + step);
        if (explicit != null) request.header(header, explicit);
        LoggerFactory.getLogger(Probe.class).info("EVENT {} context={}", step, context.get());
        request.retrieve().toBodilessEntity();
    }

    void inspect(String step) {
        Span span = tracer.currentSpan();
        Baggage baggage = tracer.getBaggage(header);
        System.out.printf("STATE %s trace=%s span=%s baggage=%s tracer=%s%n", step,
                span == null ? null : span.context().traceId(), span == null ? null : span.context().spanId(),
                baggage == null ? null : baggage.get(), tracer.getClass().getSimpleName());
    }

    @GetMapping("/probe/{name}")
    String handle(@PathVariable("name") String name) {
        switch (name) {
            case "auto" -> scope("auto-1", () -> send(name, null));
            case "existing" -> {
                try (var other = tracer.createBaggageInScope("X-Other", "other-1")) {
                    scope("existing-1", () -> send(name, null));
                }
            }
            case "restore" -> {
                inspect("before-rewrite");
                scope(UUID.randomUUID().toString(), () -> send("restore-inside", null));
                inspect("before-second");
                send("restore-after", null);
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

    void job() {
        inspect("job-before");
        send("job-1", null);
        inspect("job-before-scope");
        scope("job-1", () -> send("job-2", null));
    }

    private static class PlannedException extends RuntimeException {}
}
