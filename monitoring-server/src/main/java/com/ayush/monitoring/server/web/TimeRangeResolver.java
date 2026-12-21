package com.ayush.monitoring.server.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.server.ResponseStatusException;

/**
 * Lets handlers take a {@link TimeRange}, read from the parameters set by the time-range-input component.
 * Read once per request, so that every use sees the same "now".
 */
class TimeRangeResolver implements HandlerMethodArgumentResolver {

    private static final String ATTRIBUTE = TimeRange.class.getName();

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType() == TimeRange.class;
    }

    @Override
    public TimeRange resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
                                     NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);
        if (request.getAttribute(ATTRIBUTE) instanceof TimeRange range) {
            return range;
        }
        TimeRange range;
        try {
            range = TimeRange.of(toInteger(request.getParameter("minutes")),
                    toLong(request.getParameter("from")), toLong(request.getParameter("to")));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        request.setAttribute(ATTRIBUTE, range);
        return range;
    }

    private static Integer toInteger(String value) {
        return value == null || value.isEmpty() ? null : Integer.valueOf(value);
    }

    private static Long toLong(String value) {
        return value == null || value.isEmpty() ? null : Long.valueOf(value);
    }
}
