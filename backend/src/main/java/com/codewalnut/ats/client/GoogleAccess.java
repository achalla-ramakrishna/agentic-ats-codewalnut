package com.codewalnut.ats.client;

import jakarta.servlet.http.HttpServletRequest;
import com.codewalnut.ats.security.SessionType;
import com.codewalnut.ats.security.ViewAs;
import java.time.Instant;
import java.util.function.UnaryOperator;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * The signed-in staff member's Google access token for Calendar and Gmail, granted through the
 * {@value #REGISTRATION_ID} OAuth client and kept in their session only (ADR-0005, ADR-0006).
 */
public class GoogleAccess {

    /** Kept as "google-calendar" so the registered redirect URI stays the same. */
    public static final String REGISTRATION_ID = "google-calendar";
    public static final String CALENDAR_SCOPE = "https://www.googleapis.com/auth/calendar.events";
    public static final String GMAIL_SEND_SCOPE = "https://www.googleapis.com/auth/gmail.send";
    /** PIPE-43: the Autopilot checks interviewers' free/busy before booking. */
    public static final String GMAIL_READ_SCOPE = "https://www.googleapis.com/auth/gmail.readonly";
    /** INT-55: who joined the account's Google Meet calls. */
    public static final String MEET_READ_SCOPE = "https://www.googleapis.com/auth/meetings.space.readonly";
    public static final String FREEBUSY_SCOPE = "https://www.googleapis.com/auth/calendar.freebusy";

    /** PIPE-43: while set, Gmail and Calendar act as the Autopilot's connected account instead of the signed-in user. */
    private static final ThreadLocal<String> ACTING_AS = new ThreadLocal<>();

    /** Runs {@code work} with Gmail and Calendar using this access token (the Autopilot account). */
    public static <T> T actingAs(String accessToken, java.util.function.Supplier<T> work) {
        String before = ACTING_AS.get();
        ACTING_AS.set(accessToken);
        try {
            return work.get();
        } finally {
            if (before == null) {
                ACTING_AS.remove();
            } else {
                ACTING_AS.set(before);
            }
        }
    }

    private final ClientRegistrationRepository registrations;
    private final OAuth2AuthorizedClientRepository authorizedClients;

    /** MSG-31: the token of the company's connected account when it is this person's own, else null. */
    private final UnaryOperator<String> connectedAs;
    /** In the session: Google refused the connected account for this person, so they are asked to connect. */
    private static final String REFUSED = "ats.google.connectedRefused";

    public GoogleAccess(ClientRegistrationRepository registrations, OAuth2AuthorizedClientRepository authorizedClients) {
        this(registrations, authorizedClients, email -> null);
    }

    public GoogleAccess(ClientRegistrationRepository registrations, OAuth2AuthorizedClientRepository authorizedClients,
            UnaryOperator<String> connectedAs) {
        this.registrations = registrations;
        this.authorizedClients = authorizedClients;
        this.connectedAs = connectedAs;
    }

    public boolean available() {
        if (ACTING_AS.get() != null) {
            return true;
        }
        return registrations != null && registrations.findByRegistrationId(REGISTRATION_ID) != null;
    }

    /** The token if the user granted {@code scope} and it isn't about to expire; otherwise null. */
    public String token(String scope) {
        if (ACTING_AS.get() != null) {
            return ACTING_AS.get();
        }
        if (!available()) {
            return null;
        }
        HttpServletRequest request = RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs
                ? attrs.getRequest() : null;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (request == null || auth == null) {
            return null;
        }
        String own = sessionToken(scope, auth, request);
        return own != null ? own : connectedToken(scope, auth, request);
    }

    /** MSG-31: only for the two things connecting asks for, only for staff as themselves, and not after Google refused it. */
    private String connectedToken(String scope, Authentication auth, HttpServletRequest request) {
        boolean staff = auth.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals(SessionType.CANDIDATE.authority())
                || a.getAuthority().equals(SessionType.CLIENT.authority()));
        if (!staff || ViewAs.active() || !(CALENDAR_SCOPE.equals(scope) || GMAIL_SEND_SCOPE.equals(scope))
                || request.getSession(false) != null && request.getSession(false).getAttribute(REFUSED) != null) {
            return null;
        }
        return connectedAs.apply(auth.getName());
    }

    private String sessionToken(String scope, Authentication auth, HttpServletRequest request) {
        OAuth2AuthorizedClient client = authorizedClients.loadAuthorizedClient(REGISTRATION_ID, auth, request);
        if (client == null) {
            return null;
        }
        OAuth2AccessToken token = client.getAccessToken();
        if (token.getExpiresAt() != null && token.getExpiresAt().isBefore(Instant.now().plusSeconds(60))) {
            return null;
        }
        // Google lets people untick individual permissions on the consent screen.
        if (!token.getScopes().isEmpty() && !token.getScopes().contains(scope)) {
            return null;
        }
        return token.getTokenValue();
    }

    /** Google said the token is no longer valid: drop it so the UI asks to reconnect. */
    public void forget() {
        if (ACTING_AS.get() != null) {
            return;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs && auth != null) {
            if (authorizedClients.loadAuthorizedClient(REGISTRATION_ID, auth, attrs.getRequest()) == null) {
                attrs.getRequest().getSession().setAttribute(REFUSED, Boolean.TRUE);
            }
            authorizedClients.removeAuthorizedClient(REGISTRATION_ID, auth, attrs.getRequest(), attrs.getResponse());
        }
    }
}
