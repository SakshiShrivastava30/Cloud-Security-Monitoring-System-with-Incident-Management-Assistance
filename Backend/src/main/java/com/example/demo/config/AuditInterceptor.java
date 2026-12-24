package com.example.demo.config;

import com.example.demo.entity.AuditLog;
import com.example.demo.service.AuditService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Audit Trail: records who did what, when and from where for every change made
 * through the API (POST/PUT/PATCH/DELETE), every login attempt and every
 * generated report. Agent uploads and honeypot traffic are not user actions
 * and are skipped (they are already stored as monitoring events).
 * Passwords and request bodies are never stored.
 */
@Component
public class AuditInterceptor implements HandlerInterceptor {

    private static final Set<String> SKIP_PREFIXES = Set.of(
            "/api/monitor/events/batch",
            "/api/monitor/assets/report",
            "/api/honeypot",
            "/api/notifications");

    private static final Map<String, String> RESOURCES = Map.ofEntries(
            Map.entry("alerts", "Alert"),
            Map.entry("incidents", "Incident"),
            Map.entry("playbooks", "Playbook"),
            Map.entry("assets", "Asset"),
            Map.entry("users", "User"),
            Map.entry("teams", "Team"),
            Map.entry("reports", "Report"),
            Map.entry("compliance", "Compliance"),
            Map.entry("audit", "Audit Log"),
            Map.entry("auth", "Account"),
            Map.entry("settings", "Settings"),
            Map.entry("knowledge-base", "Knowledge Base entry"),
            Map.entry("risk-score", "Risk score"),
            Map.entry("monitor", "Monitoring"));

    private final AuditService auditService;

    public AuditInterceptor(AuditService auditService) {
        this.auditService = auditService;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {

        String path = request.getRequestURI();
        String method = request.getMethod().toUpperCase(Locale.ROOT);

        if (!path.startsWith("/api/") || "OPTIONS".equals(method)) return;
        for (String skip : SKIP_PREFIXES) {
            if (path.startsWith(skip)) return;
        }

        boolean isLogin = path.equals("/api/auth/login");
        boolean isRegister = path.equals("/api/auth/register");
        boolean isReport = "GET".equals(method)
                && (path.startsWith("/api/reports/") || path.startsWith("/api/audit/export"));

        if ("GET".equals(method) && !isReport) return;   // plain reads are not audited

        int status = response.getStatus();
        boolean ok = ex == null && status < 400;

        AuditLog entry = new AuditLog();
        entry.setHttpMethod(method);
        entry.setPath(path);
        entry.setStatusCode(status);
        entry.setOutcome(ok ? "SUCCESS" : "FAILURE");
        entry.setIpAddress(clientIp(request));

        String[] parts = path.substring("/api/".length()).split("/");

        if (isLogin || isRegister) {
            // Login uses form parameters; only the email is kept, never the password.
            entry.setUserEmail(trim(request.getParameter("email")));
            entry.setAction(isLogin ? (ok ? "LOGIN" : "LOGIN_FAILED")
                                    : (ok ? "REGISTER" : "REGISTER_FAILED"));
            entry.setResource("Account");
            entry.setDetails(isLogin
                    ? (ok ? "Signed in" : "Sign-in rejected (HTTP " + status + ")")
                    : (ok ? "New account registered" : "Registration failed (HTTP " + status + ")"));
        } else {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getName())) {
                entry.setUserEmail(auth.getName());
                entry.setUserRole(auth.getAuthorities().stream()
                        .map(GrantedAuthority::getAuthority)
                        .map(a -> a.replace("ROLE_", ""))
                        .findFirst().orElse(null));
            }

            String resourceKey = parts[0].equals("management") && parts.length > 1 ? parts[1] : parts[0];
            entry.setResource(RESOURCES.getOrDefault(resourceKey, capitalize(resourceKey)));
            entry.setResourceId(firstId(parts));
            entry.setAction(isReport ? "REPORT_GENERATED" : actionFor(method, parts));
            entry.setDetails(describe(entry, request));
        }

        auditService.record(entry);
    }

    private static String actionFor(String method, String[] parts) {
        String last = parts[parts.length - 1].toLowerCase(Locale.ROOT);
        if (java.util.Arrays.asList(parts).contains("members")) {
            return "DELETE".equals(method) ? "MEMBER_REMOVED" : "MEMBER_ADDED";
        }
        if (!isId(last) && parts.length > 1) {
            return switch (last) {
                case "acknowledge" -> "ACKNOWLEDGE";
                case "resolve" -> "RESOLVE";
                case "assign" -> "ASSIGN";
                case "team" -> "ASSIGN_TEAM";
                case "status" -> "STATUS_CHANGE";
                case "execute" -> "EXECUTE";
                case "role" -> "ROLE_CHANGE";
                case "toggle-status", "activate", "deactivate" -> "STATUS_CHANGE";
                case "actions" -> "ADD_STEP";
                case "password" -> "PASSWORD_CHANGE";
                case "calculate", "recalculate" -> "RECALCULATE";
                case "scan-request" -> "SCAN_REQUEST";
                case "system" -> "SETTINGS_CHANGE";
                case "preferences", "profile" -> "PREFERENCES_CHANGE";
                default -> switch (method) {
                    case "POST" -> "CREATE";
                    case "DELETE" -> "DELETE";
                    default -> "UPDATE";
                };
            };
        }
        return switch (method) {
            case "POST" -> "CREATE";
            case "DELETE" -> "DELETE";
            default -> "UPDATE";
        };
    }

    private static String describe(AuditLog e, HttpServletRequest request) {
        String target = e.getResource() + (e.getResourceId() != null ? " #" + e.getResourceId() : "");
        String text = switch (e.getAction()) {
            case "CREATE" -> "Created " + target;
            case "DELETE" -> "Deleted " + target;
            case "ACKNOWLEDGE" -> "Acknowledged " + target;
            case "RESOLVE" -> "Resolved " + target;
            case "ASSIGN" -> "Assigned " + target;
            case "ASSIGN_TEAM" -> "Changed team of " + target;
            case "STATUS_CHANGE" -> "Changed status of " + target;
            case "EXECUTE" -> "Executed " + target
                    + (request.getParameter("incidentId") != null
                        ? " on Incident #" + request.getParameter("incidentId") : "");
            case "REPORT_GENERATED" -> "Generated " + request.getRequestURI()
                    .replace("/api/reports/", "").replace("/api/audit/export", "audit export")
                    + " report";
            case "ADD_STEP" -> "Added a step to " + target;
            case "MEMBER_ADDED" -> "Added a member to " + target;
            case "MEMBER_REMOVED" -> "Removed a member from " + target;
            case "PASSWORD_CHANGE" -> "Changed own password";
            case "RECALCULATE" -> "Recalculated " + target;
            case "SCAN_REQUEST" -> "Requested a fresh vulnerability scan from all agents";
            case "SETTINGS_CHANGE" -> "Changed system settings";
            case "PREFERENCES_CHANGE" -> "Updated personal settings";
            default -> "Updated " + target;
        };
        return e.getOutcome().equals("SUCCESS") ? text : text + " (failed, HTTP " + e.getStatusCode() + ")";
    }

    private static String firstId(String[] parts) {
        for (int i = 1; i < parts.length; i++) {
            if (isId(parts[i])) return parts[i];
        }
        return null;
    }

    private static boolean isId(String s) {
        return s.matches("\\d+") || s.matches("[0-9a-fA-F-]{8,}");
    }

    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private static String trim(String s) {
        return s == null ? null : s.trim().toLowerCase(Locale.ROOT);
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
