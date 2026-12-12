package io.github.fcamargosribeiro.observability.autoconfigure.api;

import io.github.fcamargosribeiro.observability.security.api.FieldPolicy;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Propriedades {@code context-aware.*}: contrato público de configuração do starter.
 *
 * @param enabled     Habilita o starter. Desligado, nenhum bean dele é registrado e as validações não rodam.
 * @param correlation Configuração do Correlation ID.
 * @param propagation Configuração da propagação de saída do Correlation ID e dos campos de contexto.
 * @param fields      Campos de contexto, pelo nome em kebab-case minúsculo, que é também a chave no MDC. Campo não
 *                    declarado não é extraído. Cada campo tem header (opcional; sem ele, vem do body por
 *                    {@code @ContextField}), policy (ALLOW, MASK, HMAC ou DROP) e outbound-header (opcional: o header
 *                    em que o valor protegido segue para as origens de context-aware.propagation.field-destinations).
 * @param security    Segredos usados pelas políticas de campo.
 */
@ConfigurationProperties("context-aware")
public record ContextAwareProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue Correlation correlation,
        @DefaultValue Propagation propagation,
        @DefaultValue Map<String, Field> fields,
        @DefaultValue Security security) {

    /**
     * @param hmac Chave da política HMAC.
     */
    public record Security(@DefaultValue Hmac hmac) {
    }

    /**
     * @param key Chave da política HMAC, em Base64 padrão, com pelo menos 32 bytes decodificados (ex.: openssl rand
     *            -base64 32). Exigida quando algum campo usa HMAC. Deve vir do ambiente (variável, Secret, Vault), nunca
     *            de arquivo versionado.
     */
    public record Hmac(String key) {

        private static final String PROPERTY = "context-aware.security.hmac.key";

        private static final int MIN_KEY_BYTES = 32;

        /**
         * A chave decodificada, validada pela regra do RF-13 da SPEC-003: Base64 padrão e pelo menos 32 bytes. Os
         * espaços e quebras de linha nas pontas não fazem parte do Base64 (um segredo gravado com {@code echo} sem
         * {@code -n}), e uma chave vazia ou só com espaços conta como ausente. Única fonte da regra: a verificação de
         * inicialização e a criação do protetor usam este método.
         *
         * @return vazio se a chave estiver ausente
         * @throws IllegalStateException se a chave estiver presente e for inválida; a mensagem nomeia a propriedade e
         *                               nunca traz a chave, e a exceção do decodificador não é encadeada
         */
        public Optional<byte[]> decodedKey() {
            if (key == null || key.isBlank()) {
                return Optional.empty();
            }
            byte[] decoded;
            try {
                decoded = Base64.getDecoder().decode(key.strip());
            } catch (IllegalArgumentException notBase64) {
                throw new IllegalStateException(PROPERTY + " must be standard Base64");
            }
            if (decoded.length < MIN_KEY_BYTES) {
                throw new IllegalStateException(PROPERTY + " must have at least " + MIN_KEY_BYTES
                        + " bytes once decoded, but has " + decoded.length);
            }
            return Optional.of(decoded);
        }

        /** Nunca mostra a chave (RF-13 da SPEC-003). */
        @Override
        public String toString() {
            return "Hmac[key=" + (key == null ? "absent" : "****") + "]";
        }
    }

    /** RF-02 da SPEC-003: kebab-case minúsculo, começando por letra; o mesmo nome é a chave no MDC. */
    private static final Pattern FIELD_NAME = Pattern.compile("[a-z][a-z0-9-]*");

    /** Credenciais e tracing (F3.10): nunca viram campo. O header de correlação efetivo entra na verificação. */
    private static final Set<String> FORBIDDEN_FIELD_HEADERS =
            Set.of("authorization", "proxy-authorization", "cookie", "traceparent", "tracestate", "baggage");

    private static final String ACCEPTED_POLICIES = Arrays.stream(FieldPolicy.values())
            .map(FieldPolicy::name)
            .collect(Collectors.joining(", "));

    /** Falha na inicialização, nomeando a propriedade, em vez de falhar em silêncio nas requisições (RF-12). */
    public ContextAwareProperties {
        fields.forEach((name, field) -> validateField(name, field, correlation.header()));
    }

    private static void validateField(String name, Field field, String correlationHeader) {
        String property = "context-aware.fields." + name;
        if (!FIELD_NAME.matcher(name).matches()) {
            throw new IllegalArgumentException(property
                    + ": the field name must be lowercase kebab-case, starting with a letter (e.g. order-id)");
        }
        // Inclui a entrada vazia no YAML (context-aware.fields.foo:), que o binder entrega sem header nem política.
        if (field.policy() == null) {
            throw new IllegalArgumentException(property + ".policy must be set; the accepted policies are "
                    + ACCEPTED_POLICIES);
        }
        String header = field.header();
        if (header == null) {
            return;
        }
        if (header.isBlank() || !Correlation.isHttpToken(header)) {
            throw new IllegalArgumentException(
                    property + ".header must be a valid HTTP header name (RFC 9110 token)");
        }
        String lowercaseHeader = header.toLowerCase(Locale.ROOT);
        if (FORBIDDEN_FIELD_HEADERS.contains(lowercaseHeader) || header.equalsIgnoreCase(correlationHeader)) {
            throw new IllegalArgumentException(property + ".header must not be " + header
                    + ": credentials, the correlation header and the tracing headers never become fields");
        }
    }

    /**
     * @param header         Header HTTP de onde o valor do campo é lido. Sem header, o campo vem do body, por
     *                       {@code @ContextField}.
     * @param policy         Como o valor aparece nos logs: ALLOW, MASK, HMAC ou DROP. Obrigatória.
     * @param outboundHeader Header HTTP em que o valor protegido do campo segue nas chamadas do {@code RestClient} do
     *                       builder auto-configurado, só para as origens de
     *                       {@code context-aware.propagation.field-destinations}. Sem ele, o campo não sai do serviço.
     */
    public record Field(String header, FieldPolicy policy, String outboundHeader) {
    }

    /**
     * @param enabled           Propaga o Correlation ID do escopo ativo no header de correlação das chamadas feitas pelo
     *                          {@code RestClient} do builder auto-configurado, e os campos com outbound-header.
     *                          Desligada, a verificação de colisão do header com o baggage do tracing também não roda;
     *                          a da chave do MDC continua.
     * @param fieldDestinations Origens (esquema, host e porta, ex.: https://api.example:8443) que recebem os campos com
     *                          outbound-header. Vazia por padrão: nenhum campo sai. Não se aplica ao Correlation ID.
     */
    public record Propagation(@DefaultValue("true") boolean enabled, @DefaultValue List<String> fieldDestinations) {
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
