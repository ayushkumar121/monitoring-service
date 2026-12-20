package com.ayush.monitoring.agent;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import net.bytebuddy.asm.Advice;

/**
 * Byte Buddy copies these method bodies into DispatcherServlet.doDispatch, so they can only use
 * the app's own classes and public members of the agent. Any exception thrown here is swallowed.
 */
class DispatchAdvice {

    @Advice.OnMethodEnter(suppress = Throwable.class)
    static void enter(@Advice.Argument(0) HttpServletRequest request) {
        // An async request is dispatched twice; keep the first start time.
        if (request.getAttribute("com.ayush.monitoring.start") == null) {
            request.setAttribute("com.ayush.monitoring.start", System.nanoTime());
        }
        LogRecorder.enterRequest();
    }

    @Advice.OnMethodExit(onThrowable = Throwable.class, suppress = Throwable.class)
    static void exit(@Advice.Argument(0) HttpServletRequest request,
                     @Advice.Argument(1) HttpServletResponse response,
                     @Advice.Thrown Throwable thrown) {
        LogRecorder.exitRequest(
                request.getMethod(),
                request.getAttribute("org.springframework.web.servlet.HandlerMapping.bestMatchingPattern"),
                thrown);
        // Skip error pages and forwards, which would count the same request again.
        DispatcherType type = request.getDispatcherType();
        if (type != DispatcherType.REQUEST && type != DispatcherType.ASYNC) {
            return;
        }
        if (thrown == null && request.isAsyncStarted()) {
            return;
        }
        long start = (Long) request.getAttribute("com.ayush.monitoring.start");
        int status = thrown == null ? response.getStatus() : 500;
        RequestMetrics.record(
                request.getMethod(),
                request.getAttribute("org.springframework.web.servlet.HandlerMapping.bestMatchingPattern"),
                status,
                System.nanoTime() - start);
        TrafficMetrics.record(
                request.getRemoteAddr(),
                request.getHeaders("X-Forwarded-For"),
                request.getHeader("User-Agent"),
                request.getHeader("Referer"),
                request.getServerName(),
                status);
        if (thrown != null) {
            ErrorMetrics.recordRequest(
                    request.getMethod(),
                    request.getAttribute("org.springframework.web.servlet.HandlerMapping.bestMatchingPattern"),
                    thrown);
        }
    }
}
