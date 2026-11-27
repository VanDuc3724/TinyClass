package com.tinyclass.auth;

import com.tinyclass.common.audit.AuditEvent;
import com.tinyclass.common.audit.AuditEventRepository;
import com.tinyclass.common.web.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class LoginAudit {
    private static final Logger LOGGER = LoggerFactory.getLogger(LoginAudit.class);
    private final AuditEventRepository audit;

    public LoginAudit(AuditEventRepository audit) { this.audit = audit; }

    public void failed(String method, String code, HttpServletRequest request) {
        var trace = (String) request.getAttribute(RequestIdFilter.ATTRIBUTE);
        LOGGER.warn("Authentication failed, method={}, code={}", method, code);
        audit.save(new AuditEvent(null, "LOGIN_FAILED", "AUTHENTICATION", null, Map.of("method", method), code, trace));
    }
}
