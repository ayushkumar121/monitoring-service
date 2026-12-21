package com.ayush.monitoring.agent;

import net.bytebuddy.asm.Advice;

/** Inlined into the driver's methods without arguments, such as executeQuery(). See DispatchAdvice. */
class PreparedStatementAdvice {

    @Advice.OnMethodEnter(suppress = Throwable.class)
    static long enter(@Advice.This Object statement, @Advice.Local("sql") String outermostSql) {
        if (!QueryMetrics.isNested()) {
            outermostSql = QueryMetrics.sqlOf(statement);
        }
        return QueryMetrics.enter();
    }

    @Advice.OnMethodExit(onThrowable = Throwable.class, suppress = Throwable.class)
    static void exit(@Advice.Enter long start, @Advice.Local("sql") String outermostSql,
                     @Advice.Thrown Throwable thrown) {
        QueryMetrics.exit(outermostSql, start, thrown != null);
    }
}
