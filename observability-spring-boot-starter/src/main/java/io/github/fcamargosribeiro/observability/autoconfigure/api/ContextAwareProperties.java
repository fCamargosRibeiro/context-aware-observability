package io.github.fcamargosribeiro.observability.autoconfigure.api;

import io.github.fcamargosribeiro.observability.security.api.FieldPolicy;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.Map;
import java.util.Set;

/**
 * Propriedades {@code context-aware.*}: contrato público de configuração do starter.
 *
 * @param enabled     Habilita o starter. Desligado, nenhum bean dele é registrado e as validações não rodam.
 * @param correlation Configuração do Correlation ID.
 * @param propagation Configuração da propagação de saída do Correlation ID.
 * @param fields      Campos de contexto, pelo nome em kebab-case minúsculo, que é também a chave no MDC. Campo não
 *                    declarado não é extraído.
 */
@ConfigurationProperties("context-aware")
public record ContextAwareProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue Correlation correlation,
        @DefaultValue Propagation propagation,
        @DefaultValue Map<String, Field> fields) {

    /**
     * @param header Header HTTP de onde o valor do campo é lido. Sem header, o campo vem do body, por
     *               {@code @ContextField}.
     * @param policy Como o valor aparece nos logs: ALLOW, MASK, HMAC ou DROP. Obrigatória.
     */
    public record Field(String header, FieldPolicy policy) {
    }

    /**
     * @param enabled Propaga o Correlation ID do escopo ativo no header de correlação das chamadas feitas pelo
     *                {@code RestClient} do builder auto-configurado. Desligada, a verificação de colisão do header com o
     *                baggage do tracing também não roda; a da chave do MDC continua.
     */
    public record Propagation(@DefaultValue("true") boolean enabled) {
    }

    /**
     * @param header           Nome do header HTTP lido na entrada e devolvido na resposta.
     * @param mdcKey           Chave do MDC em que o Correlation ID é projetado. Não pode ser traceId nem spanId,
     *                         reservadas ao tracing.
     * @param returnInResponse Devolve o Correlation ID no header de resposta.
     * @param trustInbound     Preserva um Correlation ID válido recebido. Desligado, o serviço se comporta como serviço
     *                         de borda e sempre gera um ID novo (ADR-0005).
     */
    public record Correlation(
            @DefaultValue("X-Correlation-Id") String header,
            @DefaultValue("correlationId") String mdcKey,
            @DefaultValue("true") boolean returnInResponse,
            @DefaultValue("false") boolean trustInbound) {

        private static final Set<String> TRACING_MDC_KEYS = Set.of("traceId", "spanId");

        /** Falha na inicialização, nomeando a propriedade, em vez de falhar em silêncio nas requisições (RF-12). */
        public Correlation {
            if (header == null || header.isBlank()) {
                throw new IllegalArgumentException("context-aware.correlation.header must not be blank");
            }
            if (!isHttpToken(header)) {
                throw new IllegalArgumentException(
                        "context-aware.correlation.header must be a valid HTTP header name (RFC 9110 token)");
            }
            if (mdcKey == null || mdcKey.isBlank()) {
                throw new IllegalArgumentException("context-aware.correlation.mdc-key must not be blank");
            }
            if (!mdcKey.equals(mdcKey.strip()) || mdcKey.chars().anyMatch(Character::isISOControl)) {
                throw new IllegalArgumentException(
                        "context-aware.correlation.mdc-key must not have surrounding whitespace or control characters");
            }
            if (TRACING_MDC_KEYS.contains(mdcKey)) {
                throw new IllegalArgumentException(
                        "context-aware.correlation.mdc-key must not be '" + mdcKey + "', which is reserved for tracing");
            }
        }

        /** {@code token = 1*tchar}: letras e dígitos ASCII e {@code !#$%&'*+-.^_`|~} (RFC 9110 §5.6.2). */
        private static boolean isHttpToken(String value) {
            return value.chars().allMatch(c -> c < 128
                    && (Character.isLetterOrDigit(c) || "!#$%&'*+-.^_`|~".indexOf(c) >= 0));
        }
    }
}
