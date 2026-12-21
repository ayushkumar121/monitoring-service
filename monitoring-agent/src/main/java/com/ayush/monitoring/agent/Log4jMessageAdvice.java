package com.ayush.monitoring.agent;

import net.bytebuddy.asm.Advice;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.message.Message;
import org.apache.logging.log4j.spi.AbstractLogger;

/** Inlined into logMessage of Log4j's loggers. See DispatchAdvice and Instrumentations.logging. */
class Log4jMessageAdvice {

    @Advice.OnMethodEnter(suppress = Throwable.class)
    static void enter(@Advice.This AbstractLogger logger,
                      @Advice.Argument(1) Level level,
                      @Advice.Argument(3) Message message,
                      @Advice.Argument(4) Throwable error) {
        // Apps can add their own levels, so this uses the nearest usual one.
        String name = level.getStandardLevel().name();
        if (LogRecorder.isWanted(name)) {
            LogRecorder.record(name, System.currentTimeMillis(), logger.getName(),
                    message == null ? null : message.getFormattedMessage(), error);
        }
    }
}
