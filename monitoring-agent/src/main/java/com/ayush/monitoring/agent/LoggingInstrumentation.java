package com.ayush.monitoring.agent;

import net.bytebuddy.agent.builder.AgentBuilder;

import static net.bytebuddy.matcher.ElementMatchers.named;
import static net.bytebuddy.matcher.ElementMatchers.namedOneOf;
import static net.bytebuddy.matcher.ElementMatchers.takesArgument;

/**
 * Collects log lines from Logback and Log4j 2, just before they're written. Lines that the app's own
 * log configuration turns off never get this far.
 */
class LoggingInstrumentation {

    static final String LOGBACK = "ch.qos.logback.classic.Logger";
    static final String LOG4J = "org.apache.logging.log4j.core.Logger";

    static AgentBuilder addTo(AgentBuilder builder) {
        return builder
                .type(named(LOGBACK))
                .transform(new AgentBuilder.Transformer.ForAdvice()
                        .include(LoggingInstrumentation.class.getClassLoader())
                        .advice(named("callAppenders"), "com.ayush.monitoring.agent.LogbackAdvice"))
                // Log4j calls one of these two methods, never both. Async loggers have their own.
                .type(namedOneOf(LOG4J, "org.apache.logging.log4j.core.async.AsyncLogger"))
                .transform(new AgentBuilder.Transformer.ForAdvice()
                        .include(LoggingInstrumentation.class.getClassLoader())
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
}
