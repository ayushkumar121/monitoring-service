package com.ayush.monitoring.agent;

import net.bytebuddy.asm.Advice;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpResponse;

/** Inlined into Spring's AbstractClientHttpRequest.execute(), used by RestTemplate and RestClient. See DispatchAdvice. */
class HttpClientAdvice {

    @Advice.OnMethodEnter(suppress = Throwable.class)
    static long enter(@Advice.This HttpRequest request, @Advice.Local("name") String outermostName) {
        // An interceptor's request runs the real one inside it; only the outer one is counted.
        if (!ExternalCalls.isNested()) {
            outermostName = ExternalCalls.name(request.getMethod().name(), request.getURI());
        }
        return ExternalCalls.enter();
    }

    @Advice.OnMethodExit(onThrowable = Throwable.class, suppress = Throwable.class)
    static void exit(@Advice.Enter long start, @Advice.Local("name") String outermostName,
                     @Advice.Return ClientHttpResponse response, @Advice.Thrown Throwable thrown) {
        int status = 0;
        if (response != null) {
            try {
                status = response.getStatusCode().value();
            } catch (Exception e) {
                // Counted without a status.
            }
        }
        ExternalCalls.exit(outermostName, start, status, thrown != null || status >= 400);
    }
}
