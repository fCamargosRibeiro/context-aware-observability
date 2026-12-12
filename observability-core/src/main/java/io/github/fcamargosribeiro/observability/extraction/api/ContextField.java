package io.github.fcamargosribeiro.observability.extraction.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marca o componente do record do body de onde vem o valor de um campo de contexto (ADR-0003). O nome aponta para um
 * campo declarado na configuração, que define a política; um nome não declarado não é extraído (F3.3).
 */
@Target(ElementType.RECORD_COMPONENT)
@Retention(RetentionPolicy.RUNTIME)
public @interface ContextField {

    /** O nome do campo, em kebab-case minúsculo, como na configuração. */
    String value();
}
