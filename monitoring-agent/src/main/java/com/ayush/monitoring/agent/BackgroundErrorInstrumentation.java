package com.ayush.monitoring.agent;

import net.bytebuddy.agent.builder.AgentBuilder;

import static net.bytebuddy.matcher.ElementMatchers.namedOneOf;
import static net.bytebuddy.matcher.ElementMatchers.takesArgument;

/** Records exceptions from @Scheduled and @Async methods, which Spring only logs. */
class BackgroundErrorInstrumentation {

    static AgentBuilder addTo(AgentBuilder builder) {
        return builder
                .type(namedOneOf(
                        "org.springframework.scheduling.support.TaskUtils$LoggingErrorHandler",
                        "org.springframework.aop.interceptor.SimpleAsyncUncaughtExceptionHandler"))
                .transform(new AgentBuilder.Transformer.ForAdvice()
                        .include(BackgroundErrorInstrumentation.class.getClassLoader())
                        .advice(namedOneOf("handleError", "handleUncaughtException")
                                        .and(takesArgument(0, Throwable.class)),
                                "com.ayush.monitoring.agent.BackgroundErrorAdvice"));
    }
}
