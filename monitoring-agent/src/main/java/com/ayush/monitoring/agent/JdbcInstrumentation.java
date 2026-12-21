package com.ayush.monitoring.agent;

import net.bytebuddy.agent.builder.AgentBuilder;
import net.bytebuddy.description.method.MethodDescription;
import net.bytebuddy.description.type.TypeDescription;
import net.bytebuddy.matcher.ElementMatcher;

import static net.bytebuddy.matcher.ElementMatchers.hasSuperType;
import static net.bytebuddy.matcher.ElementMatchers.isAbstract;
import static net.bytebuddy.matcher.ElementMatchers.isInterface;
import static net.bytebuddy.matcher.ElementMatchers.isPublic;
import static net.bytebuddy.matcher.ElementMatchers.named;
import static net.bytebuddy.matcher.ElementMatchers.nameStartsWith;
import static net.bytebuddy.matcher.ElementMatchers.namedOneOf;
import static net.bytebuddy.matcher.ElementMatchers.not;
import static net.bytebuddy.matcher.ElementMatchers.takesArgument;
import static net.bytebuddy.matcher.ElementMatchers.takesNoArguments;

/**
 * Times every query run through any JDBC driver, including through connection pools that wrap
 * the driver's objects, such as HikariCP.
 *
 * <p>Statements that take SQL, such as executeQuery(String), are timed with that SQL. A prepared
 * statement's SQL is recorded when Connection.prepareStatement(String) returns it, and looked up
 * when it runs, since JDBC has no standard way to read it back.
 */
class JdbcInstrumentation {

    static final String LABEL = "JDBC query metrics";

    /** Classes that could be a driver's or a pool's; skips the JDK and the agent itself. */
    private static final ElementMatcher.Junction<TypeDescription> CANDIDATE = not(isInterface())
            .and(not(nameStartsWith("java.")))
            .and(not(nameStartsWith("javax.")))
            .and(not(nameStartsWith("jdk.")))
            .and(not(nameStartsWith("sun.")))
            .and(not(nameStartsWith("com.ayush.monitoring.agent.")));

    static final ElementMatcher.Junction<TypeDescription> STATEMENT =
            CANDIDATE.and(hasSuperType(named("java.sql.Statement")));

    static final ElementMatcher.Junction<TypeDescription> CONNECTION =
            CANDIDATE.and(hasSuperType(named("java.sql.Connection")));

    static AgentBuilder addTo(AgentBuilder builder) {
        ElementMatcher.Junction<MethodDescription> execute = isPublic().and(not(isAbstract())).and(namedOneOf(
                "execute", "executeQuery", "executeUpdate", "executeLargeUpdate", "executeBatch", "executeLargeBatch"));
        ElementMatcher.Junction<MethodDescription> prepare = isPublic().and(not(isAbstract()))
                .and(namedOneOf("prepareStatement", "prepareCall"))
                .and(takesArgument(0, String.class));

        ClassLoader agentLoader = JdbcInstrumentation.class.getClassLoader();
        return builder
                .type(STATEMENT)
                .transform(new AgentBuilder.Transformer.ForAdvice()
                        .include(agentLoader)
                        .advice(execute.and(takesArgument(0, String.class)),
                                "com.ayush.monitoring.agent.StatementAdvice")
                        .advice(execute.and(takesNoArguments()),
                                "com.ayush.monitoring.agent.PreparedStatementAdvice"))
                .type(CONNECTION)
                .transform(new AgentBuilder.Transformer.ForAdvice()
                        .include(agentLoader)
                        .advice(prepare, "com.ayush.monitoring.agent.PrepareAdvice"));
    }
}
