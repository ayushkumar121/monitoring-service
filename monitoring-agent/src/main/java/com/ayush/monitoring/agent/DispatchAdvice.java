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
        // An async request's transaction waits on the request between its two dispatches.
        TransactionTracer.enterRequest(request.getAttribute("com.ayush.monitoring.transaction"),
                request.getDispatcherType() == DispatcherType.REQUEST);
        request.removeAttribute("com.ayush.monitoring.transaction");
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
        boolean asyncStarted = thrown == null && request.isAsyncStarted();
        if ((type != DispatcherType.REQUEST && type != DispatcherType.ASYNC) || asyncStarted) {
            Object parked = TransactionTracer.leaveRequest(asyncStarted);
            if (parked != null) {
                request.setAttribute("com.ayush.monitoring.transaction", parked);
            }
            return;
        }
        long start = (Long) request.getAttribute("com.ayush.monitoring.start");
        long duration = System.nanoTime() - start;
        int status = thrown == null ? response.getStatus() : 500;
        Object route = request.getAttribute("org.springframework.web.servlet.HandlerMapping.bestMatchingPattern");
        RequestMetrics.record(request.getMethod(), route, status, duration);
        TrafficMetrics.record(
                request.getRemoteAddr(),
                request.getHeaders("X-Forwarded-For"),
                request.getHeader("User-Agent"),
                request.getHeader("Referer"),
                request.getServerName(),
                status);
        String fingerprint = thrown == null ? null : ErrorMetrics.recordRequest(request.getMethod(), route, thrown);
        TransactionTracer.finishRequest(request.getMethod(), route, status, duration, thrown, fingerprint);
    }
}
