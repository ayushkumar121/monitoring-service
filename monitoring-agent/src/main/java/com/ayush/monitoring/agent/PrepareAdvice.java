package com.ayush.monitoring.agent;

import net.bytebuddy.asm.Advice;

/** Inlined into Connection.prepareStatement(String, ...) and prepareCall(String, ...). See DispatchAdvice. */
class PrepareAdvice {

    @Advice.OnMethodExit(suppress = Throwable.class)
    static void exit(@Advice.Argument(0) String sql, @Advice.Return Object statement) {
        QueryMetrics.rememberSql(statement, sql);
    }
}
