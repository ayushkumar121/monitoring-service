package com.ayush.monitoring.agent;

import jakarta.servlet.http.HttpServletRequest;
import net.bytebuddy.asm.Advice;

/** Inlined into Spring's HandlerExecutionChain.applyPreHandle. See DispatchAdvice. */
class MatchAdvice {

    @Advice.OnMethodEnter(suppress = Throwable.class)
    static void enter(@Advice.Argument(0) HttpServletRequest request) {
        LogRecorder.matchRequest(
                request.getMethod(),
                request.getAttribute("org.springframework.web.servlet.HandlerMapping.bestMatchingPattern"));
    }
}
