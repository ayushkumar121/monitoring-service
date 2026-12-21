package com.ayush.monitoring.agent;

import net.bytebuddy.agent.builder.AgentBuilder;

import static net.bytebuddy.matcher.ElementMatchers.named;
import static net.bytebuddy.matcher.ElementMatchers.takesArgument;

/** Times every request handled by Spring MVC (Spring Boot 3 and later). */
class SpringMvcInstrumentation {

    static final String DISPATCHER_SERVLET = "org.springframework.web.servlet.DispatcherServlet";

    static AgentBuilder addTo(AgentBuilder builder) {
        return builder
                .type(named(DISPATCHER_SERVLET))
                // The advice is passed by name, since the servlet classes it uses may only be
                // visible to the app's class loader (as in a Spring Boot fat jar).
                .transform(new AgentBuilder.Transformer.ForAdvice()
                        .include(SpringMvcInstrumentation.class.getClassLoader())
                        .advice(named("doDispatch")
                                        .and(takesArgument(0, named("jakarta.servlet.http.HttpServletRequest"))),
                                "com.ayush.monitoring.agent.DispatchAdvice"))
                // Runs between finding the method for a request and calling it.
                .type(named("org.springframework.web.servlet.HandlerExecutionChain"))
                .transform(new AgentBuilder.Transformer.ForAdvice()
                        .include(SpringMvcInstrumentation.class.getClassLoader())
                        .advice(named("applyPreHandle")
                                        .and(takesArgument(0, named("jakarta.servlet.http.HttpServletRequest"))),
                                "com.ayush.monitoring.agent.MatchAdvice"));
    }
}
