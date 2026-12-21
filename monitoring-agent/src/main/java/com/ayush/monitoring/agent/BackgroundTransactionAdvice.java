package com.ayush.monitoring.agent;

import net.bytebuddy.asm.Advice;

/**
 * Inlined into the app's @Scheduled and @Async methods, so each run is a transaction. Two classes,
 * since Spring records their errors under different places. See DispatchAdvice.
 */
class BackgroundTransactionAdvice {

    private BackgroundTransactionAdvice() {}

    static class Scheduled {

        @Advice.OnMethodEnter(suppress = Throwable.class)
        static boolean enter() {
            return TransactionTracer.startBackground();
        }

        @Advice.OnMethodExit(onThrowable = Throwable.class, suppress = Throwable.class)
        static void exit(@Advice.Enter boolean started, @Advice.Origin("#t") String type,
                         @Advice.Origin("#m") String method, @Advice.Thrown Throwable thrown) {
            if (started) {
                TransactionTracer.finishBackground("Scheduled", type, method, thrown);
            }
        }
    }

    static class Async {

        @Advice.OnMethodEnter(suppress = Throwable.class)
        static boolean enter() {
            return TransactionTracer.startBackground();
        }

        @Advice.OnMethodExit(onThrowable = Throwable.class, suppress = Throwable.class)
        static void exit(@Advice.Enter boolean started, @Advice.Origin("#t") String type,
                         @Advice.Origin("#m") String method, @Advice.Thrown Throwable thrown) {
            if (started) {
                TransactionTracer.finishBackground("Async", type, method, thrown);
            }
        }
    }
}
