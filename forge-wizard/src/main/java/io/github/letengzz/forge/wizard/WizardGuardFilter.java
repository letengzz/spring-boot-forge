package io.github.letengzz.forge.wizard;

import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Guard #1-#3: local-only access and a server-generated token that only appears
 * in the rendered page. Guard #4 (single-run lock) lives in the engine, and
 * guard #5 (no arbitrary paths) is enforced by the candidate whitelist.
 */
@Component
public class WizardGuardFilter extends OncePerRequestFilter {

    public static final String TOKEN_HEADER = "X-Forge-Token";

    private final WizardSession session;

    public WizardGuardFilter(WizardSession session) {
        this.session = session;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (request.getRequestURI().startsWith("/api/wizard")) {
            String remote = request.getRemoteAddr();
            if (remote != null && !isLoopback(remote)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, "仅允许本机访问");
                return;
            }
            if (!session.token().equals(request.getHeader(TOKEN_HEADER))) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, "令牌无效");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private static boolean isLoopback(String address) {
        return address.equals("127.0.0.1") || address.equals("::1") || address.equals("0:0:0:0:0:0:0:1");
    }
}
