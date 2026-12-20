package com.ayush.monitoring.agent;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxy;
import net.bytebuddy.asm.Advice;

/** Inlined into Logback's Logger.callAppenders. See DispatchAdvice. */
class LogbackAdvice {

    @Advice.OnMethodEnter(suppress = Throwable.class)
    static void enter(@Advice.Argument(0) ILoggingEvent event) {
        String level = event.getLevel().toString();
        if (LogRecorder.isWanted(level)) {
            Throwable error = null;
            if (event.getThrowableProxy() instanceof ThrowableProxy) {
                error = ((ThrowableProxy) event.getThrowableProxy()).getThrowable();
            }
            LogRecorder.record(level, event.getTimeStamp(), event.getLoggerName(), event.getFormattedMessage(), error);
        }
    }
}
