package com.ayush.monitoring.agent;

import net.bytebuddy.agent.builder.AgentBuilder;
import net.bytebuddy.description.method.MethodDescription;
import net.bytebuddy.description.type.TypeDescription;
import net.bytebuddy.dynamic.DynamicType;
import net.bytebuddy.matcher.ElementMatcher;
import net.bytebuddy.utility.JavaModule;

import java.lang.instrument.Instrumentation;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static net.bytebuddy.matcher.ElementMatchers.declaresMethod;
import static net.bytebuddy.matcher.ElementMatchers.hasSuperType;
import static net.bytebuddy.matcher.ElementMatchers.isAnnotatedWith;
import static net.bytebuddy.matcher.ElementMatchers.isAbstract;
import static net.bytebuddy.matcher.ElementMatchers.isInterface;
import static net.bytebuddy.matcher.ElementMatchers.isMethod;
import static net.bytebuddy.matcher.ElementMatchers.isPublic;
import static net.bytebuddy.matcher.ElementMatchers.named;
import static net.bytebuddy.matcher.ElementMatchers.nameStartsWith;
import static net.bytebuddy.matcher.ElementMatchers.namedOneOf;
import static net.bytebuddy.matcher.ElementMatchers.not;
import static net.bytebuddy.matcher.ElementMatchers.takesArgument;
import static net.bytebuddy.matcher.ElementMatchers.takesNoArguments;

/**
 * Installs all Byte Buddy instrumentation: Spring MVC requests, JDBC queries, errors in background
 * methods, and log lines.
 *
 * <p>Advice is always passed by class name, since the classes it uses (servlet, Logback, Log4j) may
 * only be visible to the app's class loader, as in a Spring Boot fat jar.
 */
class Instrumentations {

    private static final String DISPATCHER_SERVLET = "org.springframework.web.servlet.DispatcherServlet";
    private static final String LOGBACK = "ch.qos.logback.classic.Logger";
    private static final String LOG4J = "org.apache.logging.log4j.core.Logger";
    private static final String HTTP_CLIENT = "org.springframework.http.client.AbstractClientHttpRequest";
    private static final String JDBC_LABEL = "JDBC query metrics";
    private static final String SCHEDULED = "org.springframework.scheduling.annotation.Scheduled";
    private static final String ASYNC = "org.springframework.scheduling.annotation.Async";

    /** The main class of each instrumentation, and what it collects. */
    private static final Map<String, String> LABELS = Map.of(
            DISPATCHER_SERVLET, "Spring MVC request metrics",
            HTTP_CLIENT, "outgoing HTTP calls (RestTemplate, RestClient)",
            LOGBACK, "Logback lines",
            LOG4J, "Log4j lines");

    /** JDBC classes that could be a driver's or a pool's; skips the JDK and the agent itself. */
    private static final ElementMatcher.Junction<TypeDescription> JDBC_CANDIDATE = not(isInterface())
            .and(not(nameStartsWith("java.")))
            .and(not(nameStartsWith("javax.")))
            .and(not(nameStartsWith("jdk.")))
            .and(not(nameStartsWith("sun.")))
            .and(not(nameStartsWith("com.ayush.monitoring.agent.")));

    /** The app's own classes, and libraries outside the JDK and Spring. */
    private static final ElementMatcher.Junction<TypeDescription> APP_CLASS = JDBC_CANDIDATE
            .and(not(nameStartsWith("org.springframework.")));

    private static final ElementMatcher.Junction<TypeDescription> JDBC_STATEMENT =
            JDBC_CANDIDATE.and(hasSuperType(named("java.sql.Statement")));

    private static final ElementMatcher.Junction<TypeDescription> JDBC_CONNECTION =
            JDBC_CANDIDATE.and(hasSuperType(named("java.sql.Connection")));

    private static final ClassLoader AGENT_LOADER = Instrumentations.class.getClassLoader();

    static void install(Instrumentation inst) {
        // We don't need Byte Buddy's use of sun.misc.Unsafe, which prints warnings on Java 24+.
        // The shade plugin renames this property too, so the app's own Byte Buddy isn't affected.
        System.setProperty("net.bytebuddy.safe", "true");

        AgentBuilder builder = new AgentBuilder.Default()
                .disableClassFormatChanges()
                .with(new Listener());
        builder = springMvc(builder);
        builder = jdbc(builder);
        builder = httpClient(builder);
        builder = backgroundErrors(builder);
        builder = backgroundTransactions(builder);
        builder = logging(builder);
        builder.installOn(inst);
    }

    private static AgentBuilder.Transformer.ForAdvice advice() {
        return new AgentBuilder.Transformer.ForAdvice().include(AGENT_LOADER);
    }

    /** Times every request handled by Spring MVC (Spring Boot 3 and later). */
    private static AgentBuilder springMvc(AgentBuilder builder) {
        return builder
                .type(named(DISPATCHER_SERVLET))
                .transform(advice()
                        .advice(named("doDispatch")
                                        .and(takesArgument(0, named("jakarta.servlet.http.HttpServletRequest"))),
                                "com.ayush.monitoring.agent.DispatchAdvice"))
                // Runs between finding the method for a request and calling it.
                .type(named("org.springframework.web.servlet.HandlerExecutionChain"))
                .transform(advice()
                        .advice(named("applyPreHandle")
                                        .and(takesArgument(0, named("jakarta.servlet.http.HttpServletRequest"))),
                                "com.ayush.monitoring.agent.MatchAdvice"));
    }

    /**
     * Times every query run through any JDBC driver, including through connection pools that wrap
     * the driver's objects, such as HikariCP.
     *
     * <p>Statements that take SQL, such as executeQuery(String), are timed with that SQL. A prepared
     * statement's SQL is recorded when Connection.prepareStatement(String) returns it, and looked up
     * when it runs, since JDBC has no standard way to read it back.
     */
    private static AgentBuilder jdbc(AgentBuilder builder) {
        ElementMatcher.Junction<MethodDescription> execute = isPublic().and(not(isAbstract())).and(namedOneOf(
                "execute", "executeQuery", "executeUpdate", "executeLargeUpdate", "executeBatch", "executeLargeBatch"));
        ElementMatcher.Junction<MethodDescription> prepare = isPublic().and(not(isAbstract()))
                .and(namedOneOf("prepareStatement", "prepareCall"))
                .and(takesArgument(0, String.class));

        return builder
                .type(JDBC_STATEMENT)
                .transform(advice()
                        .advice(execute.and(takesArgument(0, String.class)),
                                "com.ayush.monitoring.agent.StatementAdvice")
                        .advice(execute.and(takesNoArguments()),
                                "com.ayush.monitoring.agent.PreparedStatementAdvice"))
                .type(JDBC_CONNECTION)
                .transform(advice()
                        .advice(prepare, "com.ayush.monitoring.agent.PrepareAdvice"));
    }

    /**
     * Times outgoing HTTP calls made with Spring's RestTemplate and RestClient, whichever library sends
     * them. Every request of theirs, including ones wrapped by interceptors, runs this method.
     */
    private static AgentBuilder httpClient(AgentBuilder builder) {
        return builder
                .type(named(HTTP_CLIENT))
                .transform(advice()
                        .advice(named("execute").and(takesNoArguments()),
                                "com.ayush.monitoring.agent.HttpClientAdvice"));
    }

    /** Records exceptions from @Scheduled and @Async methods, which Spring only logs. */
    private static AgentBuilder backgroundErrors(AgentBuilder builder) {
        return builder
                .type(namedOneOf(
                        "org.springframework.scheduling.support.TaskUtils$LoggingErrorHandler",
                        "org.springframework.aop.interceptor.SimpleAsyncUncaughtExceptionHandler"))
                .transform(advice()
                        .advice(namedOneOf("handleError", "handleUncaughtException")
                                        .and(takesArgument(0, Throwable.class)),
                                "com.ayush.monitoring.agent.BackgroundErrorAdvice"));
    }

    /** Makes each run of the app's @Scheduled and @Async methods a transaction. */
    private static AgentBuilder backgroundTransactions(AgentBuilder builder) {
        ElementMatcher.Junction<MethodDescription> scheduled = isMethod().and(not(isAbstract()))
                .and(isAnnotatedWith(named(SCHEDULED)));
        ElementMatcher.Junction<MethodDescription> async = isMethod().and(not(isAbstract()))
                .and(isAnnotatedWith(named(ASYNC))).and(not(isAnnotatedWith(named(SCHEDULED))));
        return builder
                .type(APP_CLASS.and(declaresMethod(scheduled.or(async))))
                .transform(advice()
                        .advice(scheduled, "com.ayush.monitoring.agent.BackgroundTransactionAdvice$Scheduled")
                        .advice(async, "com.ayush.monitoring.agent.BackgroundTransactionAdvice$Async"));
    }

    /**
     * Collects log lines from Logback and Log4j 2, just before they're written. Lines that the app's own
     * log configuration turns off never get this far.
     */
    private static AgentBuilder logging(AgentBuilder builder) {
        return builder
                .type(named(LOGBACK))
                .transform(advice()
                        .advice(named("callAppenders"), "com.ayush.monitoring.agent.LogbackAdvice"))
                // Log4j calls one of these two methods, never both. Async loggers have their own.
                .type(namedOneOf(LOG4J, "org.apache.logging.log4j.core.async.AsyncLogger"))
                .transform(advice()
                        .advice(named("logMessage")
                                        .and(takesArgument(1, named("org.apache.logging.log4j.Level")))
                                        .and(takesArgument(3, named("org.apache.logging.log4j.message.Message")))
                                        .and(takesArgument(4, Throwable.class)),
                                "com.ayush.monitoring.agent.Log4jMessageAdvice")
                        .advice(named("log")
                                        .and(takesArgument(0, named("org.apache.logging.log4j.Level")))
                                        .and(takesArgument(4, named("org.apache.logging.log4j.message.Message")))
                                        .and(takesArgument(5, Throwable.class)),
                                "com.ayush.monitoring.agent.Log4jLocationAdvice"));
    }

    private static class Listener extends AgentBuilder.Listener.Adapter {

        /** JDBC instrumentation matches many classes (driver, pool), so it's logged once. */
        private final AtomicBoolean jdbcLogged = new AtomicBoolean();

        @Override
        public void onTransformation(TypeDescription type, ClassLoader loader, JavaModule module,
                                     boolean loaded, DynamicType dynamicType) {
            String label = LABELS.get(type.getName());
            if (label == null && JDBC_STATEMENT.matches(type) && jdbcLogged.compareAndSet(false, true)) {
                label = JDBC_LABEL;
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
