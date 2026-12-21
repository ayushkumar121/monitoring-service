package com.ayush.monitoring.server.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

/**
 * When the side panel loads a page, it sets the X-Panel header and gets only the page's "panel" fragment.
 * So handlers just name the page.
 */
class PanelInterceptor implements HandlerInterceptor {

    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler,
                           ModelAndView mav) {
        if (mav == null || !"true".equals(request.getHeader("X-Panel"))) {
            return;
        }
        String view = mav.getViewName();
        if (view != null && !view.startsWith("redirect:") && !view.contains("::")) {
            mav.setViewName(view + " :: panel");
        }
    }
}
