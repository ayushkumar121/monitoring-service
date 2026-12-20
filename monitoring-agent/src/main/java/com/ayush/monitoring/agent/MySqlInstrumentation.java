package com.ayush.monitoring.agent;

import net.bytebuddy.agent.builder.AgentBuilder;
import net.bytebuddy.description.method.MethodDescription;
import net.bytebuddy.matcher.ElementMatcher;

import static net.bytebuddy.matcher.ElementMatchers.isPublic;
import static net.bytebuddy.matcher.ElementMatchers.namedOneOf;
import static net.bytebuddy.matcher.ElementMatchers.takesArgument;
import static net.bytebuddy.matcher.ElementMatchers.takesNoArguments;

/** Times every query run through MySQL Connector/J 8 and later. */
class MySqlInstrumentation {

    static final String STATEMENT = "com.mysql.cj.jdbc.StatementImpl";

    static AgentBuilder addTo(AgentBuilder builder) {
        ElementMatcher.Junction<MethodDescription> execute = isPublic().and(namedOneOf(
                "execute", "executeQuery", "executeUpdate", "executeLargeUpdate", "executeBatch", "executeLargeBatch"));

        return builder
                .type(namedOneOf(STATEMENT,
                        "com.mysql.cj.jdbc.ClientPreparedStatement",
                        "com.mysql.cj.jdbc.ServerPreparedStatement",
                        "com.mysql.cj.jdbc.CallableStatement"))
                .transform(new AgentBuilder.Transformer.ForAdvice()
                        .include(MySqlInstrumentation.class.getClassLoader())
                        .advice(execute.and(takesArgument(0, String.class)),
                                "com.ayush.monitoring.agent.StatementAdvice")
                        .advice(execute.and(takesNoArguments()),
                                "com.ayush.monitoring.agent.PreparedStatementAdvice"));
    }
}
