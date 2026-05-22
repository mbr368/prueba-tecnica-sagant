package com.hub.notification.infrastructure.config;

import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;
import java.util.Map;

public class MdcTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable runnable) {
        Map<String, String> contextMap = MDC.getCopyOfContextMap();
        return new MdcComparableRunnable(runnable, contextMap);
    }

    public static class MdcComparableRunnable implements Runnable, Comparable<MdcComparableRunnable> {
        private final Runnable delegate;
        private final Map<String, String> contextMap;

        public MdcComparableRunnable(Runnable delegate, Map<String, String> contextMap) {
            this.delegate = delegate;
            this.contextMap = contextMap;
        }

        @Override
        public void run() {
            if (contextMap != null) {
                MDC.setContextMap(contextMap);
            } else {
                MDC.clear();
            }
            try {
                delegate.run();
            } finally {
                MDC.clear();
            }
        }

        @Override
        @SuppressWarnings("unchecked")
        public int compareTo(MdcComparableRunnable other) {
            Comparable<Object> thisComparable = getComparable(this.delegate);
            Comparable<Object> otherComparable = getComparable(other.delegate);

            if (thisComparable != null && otherComparable != null) {
                return thisComparable.compareTo(otherComparable);
            } else if (thisComparable != null) {
                return -1;
            } else if (otherComparable != null) {
                return 1;
            }
            return 0;
        }

        private Comparable<Object> getComparable(Runnable r) {
            if (r == null) {
                return null;
            }
            if (r instanceof Comparable) {
                return (Comparable<Object>) r;
            }
            if (r instanceof MdcComparableRunnable) {
                return getComparable(((MdcComparableRunnable) r).delegate);
            }
            // Desempaquetado reflexivo para envolturas del framework (lambdas, aspect proxies, anonymous classes)
            try {
                Class<?> clazz = r.getClass();
                while (clazz != null && clazz != Object.class) {
                    for (java.lang.reflect.Field field : clazz.getDeclaredFields()) {
                        if (Runnable.class.isAssignableFrom(field.getType())) {
                            field.setAccessible(true);
                            Runnable inner = (Runnable) field.get(r);
                            if (inner != null && inner != r) { // Evitamos autoreferencias infinitas
                                Comparable<Object> comp = getComparable(inner);
                                if (comp != null) {
                                    return comp;
                                }
                            }
                        }
                    }
                    clazz = clazz.getSuperclass();
                }
            } catch (Exception e) {
                // Silencioso
            }
            return null;
        }
    }
}
