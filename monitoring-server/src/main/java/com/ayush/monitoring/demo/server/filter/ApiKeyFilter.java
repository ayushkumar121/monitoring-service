package com.ayush.monitoring.demo.server.filter;

import com.ayush.monitoring.demo.server.utils.CryptoUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@RequiredArgsConstructor
public class ApiKeyFilter extends OncePerRequestFilter {

    private final JdbcClient jdbc;

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String key = req.getHeader("X-API-Key");
        if (key != null) {
            jdbc.sql("SELECT namespace_id FROM api_keys WHERE key_hash = ? AND revoked_at IS NULL")
                    .param(CryptoUtils.sha256(key))
                    .query(Long.class)
                    .optional()
                    .ifPresent(namespaceId -> {
                        var context = SecurityContextHolder.createEmptyContext();
                        context.setAuthentication(
                                UsernamePasswordAuthenticationToken.authenticated(namespaceId, null, List.of()));
                        SecurityContextHolder.setContext(context);
                    });
        }
        chain.doFilter(req, res);
    }
}