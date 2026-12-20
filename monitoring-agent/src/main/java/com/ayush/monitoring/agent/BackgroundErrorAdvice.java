package com.ayush.monitoring.agent;

import net.bytebuddy.asm.Advice;

/** Inlined into Spring's default handlers for errors in scheduled and async methods. See DispatchAdvice. */
class BackgroundErrorAdvice {

    @Advice.OnMethodEnter(suppress = Throwable.class)
    static void enter(@Advice.Origin("#t") String handlerType, @Advice.Argument(0) Throwable error) {
        ErrorMetrics.recordBackground(handlerType, error);
    }
}
