package io.github.fcamargosribeiro.observability.context.api;

import java.util.ArrayList;
import java.util.List;

/**
 * Armazenamento do contexto de execução por thread, sem herança entre threads (RNF-04).
 * <p>
 * Os escopos abertos numa thread formam uma pilha. O fechamento segue o ADR-0010: fechar de novo não tem efeito,
 * fechar um escopo com internos abertos encerra também os internos, e fechar em outra thread lança
 * {@link IllegalStateException} sem alterar contexto. Os listeners de um escopo valem também para os escopos
 * abertos dentro dele.
 */
final class ContextStorage {

    private static final ThreadLocal<Frame> TOP = new ThreadLocal<>();

    private ContextStorage() {
    }

    static ExecutionContext get() {
        Frame top = TOP.get();
        return top == null ? ExecutionContext.empty() : top.context;
    }

    static ContextScope activate(ExecutionContext context, ContextActivationListener listener) {
        Frame parent = TOP.get();
        List<ContextActivationListener> listeners = new ArrayList<>(parent == null ? List.of() : parent.listeners);
        if (listener != null) {
            listeners.add(listener);
        }
        Frame frame = new Frame(context, parent, Thread.currentThread(), List.copyOf(listeners));
        TOP.set(frame);
        try {
            for (ContextActivationListener each : frame.listeners) {
                frame.restorations.add(each.onActivation(context));
            }
        } catch (RuntimeException | Error failure) {
            // Nenhum escopo chega a quem abriu: desfaz as ativações já feitas e devolve o topo anterior.
            RuntimeException restorationFailure = frame.pop(null);
            if (restorationFailure != null) {
                failure.addSuppressed(restorationFailure);
            }
            throw failure;
        }
        return frame;
    }

    private static final class Frame implements ContextScope {

        private final ExecutionContext context;
        private final Frame parent;
        private final Thread owner;
        private final List<ContextActivationListener> listeners;
        private final List<Runnable> restorations = new ArrayList<>();
        private boolean closed;

        private Frame(ExecutionContext context, Frame parent, Thread owner, List<ContextActivationListener> listeners) {
            this.context = context;
            this.parent = parent;
            this.owner = owner;
            this.listeners = listeners;
        }

        @Override
        public void close() {
            if (Thread.currentThread() != owner) {
                throw new IllegalStateException("A context scope must be closed on the thread that opened it");
            }
            if (closed) {
                return;
            }
            if (!isOnStack()) {
                closed = true;
                return;
            }
            // Desempilha até este escopo, mesmo que alguma restauração falhe; a primeira falha sobe ao final.
            RuntimeException failure = null;
            Frame top;
            do {
                top = TOP.get();
                failure = top.pop(failure);
            } while (top != this);
            if (failure != null) {
                throw failure;
            }
        }

        private boolean isOnStack() {
            for (Frame frame = TOP.get(); frame != null; frame = frame.parent) {
                if (frame == this) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Roda cada restauração isolada das outras, na ordem inversa, e devolve o topo ao escopo pai mesmo quando
         * alguma falha. Devolve a primeira falha (as seguintes ficam como suprimidas) ou {@code null}.
         */
        private RuntimeException pop(RuntimeException failure) {
            closed = true;
            try {
                for (int i = restorations.size() - 1; i >= 0; i--) {
                    try {
                        restorations.get(i).run();
                    } catch (RuntimeException restorationFailure) {
                        if (failure == null) {
                            failure = restorationFailure;
                        } else {
                            failure.addSuppressed(restorationFailure);
                        }
                    }
                }
            } finally {
                if (parent == null) {
                    TOP.remove();
                } else {
                    TOP.set(parent);
                }
            }
            return failure;
        }
    }
}
