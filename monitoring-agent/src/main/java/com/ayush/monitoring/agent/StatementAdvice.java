package com.ayush.monitoring.agent;

import net.bytebuddy.asm.Advice;

/** Inlined into the driver's methods that take SQL, such as executeQuery(String). See DispatchAdvice. */
class StatementAdvice {

    @Advice.OnMethodEnter(suppress = Throwable.class)
    static long enter(@Advice.Argument(0) String sql, @Advice.Local("sql") String outermostSql) {
        if (!QueryMetrics.isNested()) {
            outermostSql = sql;
        }
        return QueryMetrics.enter();
    }

    @Advice.OnMethodExit(onThrowable = Throwable.class, suppress = Throwable.class)
    static void exit(@Advice.Enter long start, @Advice.Local("sql") String outermostSql,
                     @Advice.Thrown Throwable thrown) {
        QueryMetrics.exit(outermostSql, start, thrown != null);
    }
}
