package io.github.fcamargosribeiro.observability.context.api;

/**
 * Armazenamento do contexto de execução por thread, sem herança entre threads (RNF-04).
 */
final class ContextStorage {

    private static final ThreadLocal<ExecutionContext> CURRENT = new ThreadLocal<>();

    private ContextStorage() {
    }

    static ExecutionContext get() {
        ExecutionContext context = CURRENT.get();
        return context == null ? ExecutionContext.empty() : context;
    }

    static ContextScope activate(ExecutionContext context) {
        ExecutionContext previous = CURRENT.get();
        CURRENT.set(context);
        return () -> restore(previous);
    }

    private static void restore(ExecutionContext previous) {
        if (previous == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(previous);
        }
    }
}
