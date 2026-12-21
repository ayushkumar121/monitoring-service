package com.ayush.monitoring.agent;

import net.bytebuddy.agent.builder.AgentBuilder;
import net.bytebuddy.description.type.TypeDescription;
import net.bytebuddy.dynamic.DynamicType;
import net.bytebuddy.utility.JavaModule;

import java.lang.instrument.Instrumentation;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** Installs all Byte Buddy instrumentation. */
class Instrumentations {

    /** The main class of each instrumentation, and what it collects. */
    private static final Map<String, String> LABELS = Map.of(
            SpringMvcInstrumentation.DISPATCHER_SERVLET, "Spring MVC request metrics",
            LoggingInstrumentation.LOGBACK, "Logback lines",
            LoggingInstrumentation.LOG4J, "Log4j lines");

    static void install(Instrumentation inst) {
        // We don't need Byte Buddy's use of sun.misc.Unsafe, which prints warnings on Java 24+.
        // The shade plugin renames this property too, so the app's own Byte Buddy isn't affected.
        System.setProperty("net.bytebuddy.safe", "true");

        AgentBuilder builder = new AgentBuilder.Default()
                .disableClassFormatChanges()
                .with(new Listener());
        builder = SpringMvcInstrumentation.addTo(builder);
        builder = JdbcInstrumentation.addTo(builder);
        builder = BackgroundErrorInstrumentation.addTo(builder);
        builder = LoggingInstrumentation.addTo(builder);
        builder.installOn(inst);
    }

    private static class Listener extends AgentBuilder.Listener.Adapter {

        /** JDBC instrumentation matches many classes (driver, pool), so it's logged once. */
        private final AtomicBoolean jdbcLogged = new AtomicBoolean();

        @Override
        public void onTransformation(TypeDescription type, ClassLoader loader, JavaModule module,
                                     boolean loaded, DynamicType dynamicType) {
            String label = LABELS.get(type.getName());
            if (label == null && JdbcInstrumentation.STATEMENT.matches(type) && jdbcLogged.compareAndSet(false, true)) {
                label = JdbcInstrumentation.LABEL;
            }
            if (label != null) {
                MonitoringAgent.log("collecting " + label);
            }
        }

        @Override
        public void onError(String typeName, ClassLoader loader, JavaModule module,
                            boolean loaded, Throwable error) {
            // Called for any class; the app keeps running with the original one.
            String label = LABELS.get(typeName);
            if (label != null) {
                MonitoringAgent.log("could not collect " + label + ": " + error);
            }
        }
    }
}
