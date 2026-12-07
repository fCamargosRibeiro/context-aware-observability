package io.github.fcamargosribeiro.observability.componenttest;

import com.sun.net.httpserver.HttpServer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Destinatário HTTP local das chamadas de saída (SPEC-002, seam 1): o {@link HttpServer} do JDK em
 * {@code 127.0.0.1}, porta efêmera, sem nada do starter. Registra todos os valores de todos os headers de cada
 * chamada recebida.
 * <p>
 * O destinatário vive enquanto o contexto de teste estiver em cache. Por isso cada teste chama
 * {@link RecordingReceiver#clear()} ao terminar, e nenhuma chamada registrada passa para o teste seguinte.
 * Importa também o {@link OutboundCallController}, que faz as chamadas.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import(OutboundCallController.class)
class OutboundReceiverConfiguration {

    @Bean(destroyMethod = "stop")
    RecordingReceiver recordingReceiver() throws IOException {
        return RecordingReceiver.start();
    }

    static final class RecordingReceiver {

        private static final String CALLS_PATH = "/calls/";

        private final HttpServer server;
        private final Map<String, List<ReceivedCall>> callsById = new ConcurrentHashMap<>();

        private RecordingReceiver(HttpServer server) {
            this.server = server;
        }

        static RecordingReceiver start() throws IOException {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            var receiver = new RecordingReceiver(server);
            server.createContext(CALLS_PATH, exchange -> {
                String callId = exchange.getRequestURI().getPath().substring(CALLS_PATH.length());
                var headers = new TreeMap<String, List<String>>(String.CASE_INSENSITIVE_ORDER);
                exchange.getRequestHeaders().forEach((name, values) -> headers.put(name, List.copyOf(values)));
                receiver.callsById.computeIfAbsent(callId, id -> new CopyOnWriteArrayList<>())
                        .add(new ReceivedCall(headers));
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
            });
            server.start();
            return receiver;
        }

        /** Endereço para o qual a aplicação de teste faz a chamada identificada por {@code callId}. */
        URI uriFor(String callId) {
            InetSocketAddress address = server.getAddress();
            return URI.create("http://" + address.getHostString() + ":" + address.getPort() + CALLS_PATH + callId);
        }

        List<ReceivedCall> callsWith(String callId) {
            return List.copyOf(callsById.getOrDefault(callId, List.of()));
        }

        /** Esquece todas as chamadas registradas. */
        void clear() {
            callsById.clear();
        }

        void stop() {
            server.stop(0);
        }
    }

    /** Headers de uma chamada recebida, com o nome sem distinção de caixa, como no HTTP. */
    record ReceivedCall(Map<String, List<String>> headers) {

        /** Todos os valores do header, um por ocorrência; vazio se o header não chegou. */
        List<String> values(String header) {
            return headers.getOrDefault(header, List.of());
        }
    }
}
