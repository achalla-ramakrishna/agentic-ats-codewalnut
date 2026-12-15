package com.codewalnut.ats.config;

import java.util.List;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Staff sign-in settings.
 *
 * @param allowedDomains email domains allowed to sign in or be provisioned (e.g. codewalnut.com)
 * @param bootstrapAdmins emails auto-provisioned as ADMIN on first sign-in, so a fresh install
 *     has someone who can create the other users
 * @param devLoginEnabled enables the dev login; only honoured in the dev and demo profiles
 * @param demoAccessCode shared code the demo login requires (demo profile; must be set there)
 * @param successUrl where the browser lands after a successful Google sign-in
 * @param failureUrl where the browser lands after a rejected Google sign-in
 * @param autoJoinDomains email domains whose people get a staff account the first time they sign in with Google,
 *     without an admin adding them (e.g. leadwalnut.com)
 * @param autoJoinRole the role those accounts get (RECRUITER unless set); admins change it under Users
 */
@ConfigurationProperties(prefix = "ats.auth")
public record AuthProperties(
        List<String> allowedDomains,
        List<String> bootstrapAdmins,
        boolean devLoginEnabled,
        String demoAccessCode,
        String successUrl,
        String failureUrl,
        List<String> autoJoinDomains,
        String autoJoinRole) {

    public AuthProperties {
        allowedDomains = normalize(allowedDomains);
        autoJoinDomains = normalize(autoJoinDomains).stream().map(d -> d.startsWith("@") ? d.substring(1) : d).toList();
        autoJoinRole = autoJoinRole == null || autoJoinRole.isBlank() ? "RECRUITER" : autoJoinRole.trim().toUpperCase(Locale.ROOT);
        bootstrapAdmins = normalize(bootstrapAdmins);
        demoAccessCode = demoAccessCode == null ? "" : demoAccessCode.trim();
        successUrl = successUrl == null ? "/" : successUrl;
        failureUrl = failureUrl == null ? "/login?error" : failureUrl;
    }

    public boolean isAllowedEmail(String email) {
        int at = email.lastIndexOf('@');
        String domain = at > 0 ? email.substring(at + 1).toLowerCase(Locale.ROOT) : "";
        return at > 0 && (allowedDomains.contains(domain) || autoJoinDomains.contains(domain));
    }

    /** Anyone at one of these domains gets a staff account on their first Google sign-in. */
    public boolean isAutoJoin(String email) {
        int at = email.lastIndexOf('@');
        return at > 0 && autoJoinDomains.contains(email.substring(at + 1).toLowerCase(Locale.ROOT));
    }

    public boolean isBootstrapAdmin(String email) {
        return bootstrapAdmins.contains(email);
    }

    private static List<String> normalize(List<String> values) {
        if (values == null) {
            return List.of();
        }
        return values.stream()
                .map(String::trim)
                .filter(v -> !v.isEmpty())
                .map(v -> v.toLowerCase(Locale.ROOT))
                .toList();
    }
}
