package io.github.fcamargosribeiro.observability.componenttest;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Trata só a {@link ProbeController.HandledProbeException}; as demais exceções seguem sem tratamento. */
@RestControllerAdvice
class ProbeExceptionHandler {

    @ExceptionHandler(ProbeController.HandledProbeException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    void handle() {
    }
}
