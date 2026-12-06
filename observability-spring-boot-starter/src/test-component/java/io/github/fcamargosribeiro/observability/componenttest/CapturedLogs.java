package io.github.fcamargosribeiro.observability.componenttest;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import java.util.List;

/**
 * Captura os eventos de um logger com o MDC congelado no momento da emissão, para que a verificação
 * seja feita pelo log e não pelo estado atual do MDC (CODING_STANDARDS §6).
 */
final class CapturedLogs implements AutoCloseable {

    private final Logger logger;
    private final Level previousLevel;
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>() {
        @Override
        protected void append(ILoggingEvent event) {
            event.prepareForDeferredProcessing();
            super.append(event);
        }
    };

    private CapturedLogs(Logger logger, Level level) {
        this.logger = logger;
        this.previousLevel = logger.getLevel();
        if (level != null) {
            logger.setLevel(level);
        }
        appender.start();
        logger.addAppender(appender);
    }

    static CapturedLogs of(org.slf4j.Logger logger) {
        return new CapturedLogs((Logger) logger, null);
    }

    /**
     * Captura o logger e seus descendentes em DEBUG, o nível dos diagnósticos do starter, e restaura o nível
     * anterior ao fechar.
     */
    static CapturedLogs atDebug(String loggerName) {
        return new CapturedLogs((Logger) org.slf4j.LoggerFactory.getLogger(loggerName), Level.DEBUG);
    }

    List<ILoggingEvent> events() {
        return List.copyOf(appender.list);
    }

    /** Eventos de loggers fora do prefixo informado (por exemplo, para excluir os loggers da aplicação de teste). */
    List<ILoggingEvent> eventsOutside(String loggerPrefix) {
        return appender.list.stream()
                .filter(event -> !event.getLoggerName().startsWith(loggerPrefix))
                .toList();
    }

    List<String> loggerNames() {
        return appender.list.stream().map(ILoggingEvent::getLoggerName).toList();
    }

    List<String> mdcValues(String key) {
        return appender.list.stream()
                .map(event -> event.getMDCPropertyMap().get(key))
                .toList();
    }

    @Override
    public void close() {
        logger.detachAppender(appender);
        appender.stop();
        logger.setLevel(previousLevel);
    }
}
