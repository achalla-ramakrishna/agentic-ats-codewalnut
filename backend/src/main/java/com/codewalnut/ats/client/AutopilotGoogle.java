package com.codewalnut.ats.client;

import com.codewalnut.ats.domain.AutopilotAccount;
import com.codewalnut.ats.repository.AutopilotAccountRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * PIPE-43: the Google account the Autopilot uses while nobody is signed in. Its refresh token is stored encrypted
 * (AES-GCM, key from ATS_SECRET_KEY, or derived from the Google client secret when that isn't set); access tokens are
 * refreshed from it and cached until they expire.
 */
@Slf4j
@Component
public class AutopilotGoogle {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final AutopilotAccountRepository accounts;
    private final ObjectProvider<ClientRegistrationRepository> registrations;
    private final RestClient rest;
    private final String secretKey;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    /** One reading of the inbox can take minutes, and keeps its token to the end. */
    private static final Duration LEFT = Duration.ofMinutes(15);

    /** connection: the stored refresh token it came from. After connecting again, the old access token must not be used: it lacks what was newly allowed. */
    private record Cached(String connection, String token, Instant expiresAt) {}

    public AutopilotGoogle(AutopilotAccountRepository accounts, ObjectProvider<ClientRegistrationRepository> registrations,
            RestClient.Builder builder, @Value("${ats.secret-key:}") String secretKey) {
        this.accounts = accounts;
        this.registrations = registrations;
        this.rest = builder.clone().build();
        this.secretKey = secretKey;
    }

    private ClientRegistration registration() {
        ClientRegistrationRepository repo = registrations.getIfAvailable();
        return repo == null ? null : repo.findByRegistrationId(GoogleAccess.REGISTRATION_ID);
    }

    /** A Google sign-in client is configured, so an account can be connected. */
    public boolean configured() {
        return registration() != null;
    }

    public String encrypt(String plain) {
        try {
            byte[] iv = new byte[12];
            RANDOM.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            byte[] out = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] all = new byte[iv.length + out.length];
            System.arraycopy(iv, 0, all, 0, iv.length);
            System.arraycopy(out, 0, all, iv.length, out.length);
            return Base64.getEncoder().encodeToString(all);
        } catch (Exception e) {
            throw new IllegalStateException("Couldn't encrypt the token", e);
        }
    }

    String decrypt(String stored) {
        try {
            byte[] all = Base64.getDecoder().decode(stored);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, all, 0, 12));
            return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new CalendarException("The Autopilot's Google connection can't be read any more. Connect the account again.");
        }
    }

    private SecretKeySpec key() throws Exception {
        String material = StringUtils.hasText(secretKey) ? secretKey
                : registration() == null ? null : registration().getClientSecret();
        if (!StringUtils.hasText(material)) {
            throw new IllegalStateException("No key to protect the Autopilot's Google token (set ATS_SECRET_KEY)");
        }
        byte[] k = MessageDigest.getInstance("SHA-256").digest(("ats-autopilot:" + material).getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(k, "AES");
    }

    /** The connected account's email, or null when none is connected (current company). */
    /** PIPE-50: the connected account granted read access to its inbox. */
    public boolean canRead() {
        return accounts.findFirstByOrderByConnectedAtDesc().map(AutopilotAccount::isCanRead).orElse(false);
    }

    public String accountEmail() {
        return accounts.findFirstByOrderByConnectedAtDesc().map(AutopilotAccount::getEmail).orElse(null);
    }

    /** An access token for the current company's connected account. Throws CalendarNotConnectedException when none. */
    @SuppressWarnings("unchecked")
    public String accessToken() {
        AutopilotAccount account = accounts.findFirstByOrderByConnectedAtDesc().orElseThrow(CalendarNotConnectedException::new);
        Cached c = cache.get(account.getId().toString());
        if (c != null && c.connection().equals(account.getRefreshToken()) && c.expiresAt().isAfter(Instant.now().plus(LEFT))) {
            return c.token();
        }
        ClientRegistration reg = registration();
        if (reg == null) {
            throw new CalendarException("Google isn't set up for this app.");
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", decrypt(account.getRefreshToken()));
        form.add("client_id", reg.getClientId());
        form.add("client_secret", reg.getClientSecret());
        try {
            Map<String, Object> body = rest.post().uri("https://oauth2.googleapis.com/token")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(Map.class);
            String token = body == null ? null : (String) body.get("access_token");
            if (token == null) {
                throw new CalendarException("Google didn't return an access token.");
            }
            long seconds = body.get("expires_in") instanceof Number n ? n.longValue() : 3000;
            cache.put(account.getId().toString(), new Cached(account.getRefreshToken(), token, Instant.now().plusSeconds(seconds)));
            return token;
        } catch (RestClientResponseException e) {
            log.warn("Autopilot token refresh failed with HTTP {}: {}", e.getStatusCode().value(), e.getResponseBodyAsString());
            if (e.getStatusCode().value() == 400 || e.getStatusCode().value() == 401) {
                throw new CalendarException("The Autopilot's Google access was revoked or expired. Connect the account again.");
            }
            throw new CalendarException("Couldn't reach Google just now.");
        }
    }

    /** Runs work with Gmail and Calendar as this account; with the stand-ins of dev, demo and tests it just runs. */
    public <T> T acting(MailClient mail, java.util.function.Supplier<T> work) {
        return mail instanceof GmailClient ? GoogleAccess.actingAs(accessToken(), work) : work.get();
    }

    /**
     * MSG-31: the token when this Google account is the signed-in person's own, so they don't connect it a second time after each
     * sign-in; null when it is somebody else's or Google refuses.
     */
    public String ownToken(String email) {
        if (email == null || !email.equalsIgnoreCase(accountEmail())) {
            return null;
        }
        try {
            return accessToken();
        } catch (CalendarNotConnectedException | CalendarException e) {
            return null;
        }
    }

    /** The email of the Google account an access token belongs to (needs the email scope). */
    @SuppressWarnings("unchecked")
    public String emailOf(String accessToken) {
        Map<String, Object> info = rest.get().uri("https://www.googleapis.com/oauth2/v3/userinfo")
                .header("Authorization", "Bearer " + accessToken).retrieve().body(Map.class);
        return info == null ? null : (String) info.get("email");
    }

    /** Busy periods of these calendars between from and to; empty when Google won't say (e.g. outside the domain). */
    @SuppressWarnings("unchecked")
    public List<Instant[]> busy(String accessToken, List<String> emails, Instant from, Instant to) {
        try {
            Map<String, Object> body = rest.post().uri("https://www.googleapis.com/calendar/v3/freeBusy")
                    .header("Authorization", "Bearer " + accessToken)
                    .body(Map.of("timeMin", from.toString(), "timeMax", to.toString(),
                            "items", emails.stream().map(e -> Map.of("id", e)).toList()))
                    .retrieve().body(Map.class);
            List<Instant[]> out = new java.util.ArrayList<>();
            Map<String, Object> cals = body == null ? Map.of() : (Map<String, Object>) body.getOrDefault("calendars", Map.of());
            for (Object cal : cals.values()) {
                for (Object b : (List<Object>) ((Map<String, Object>) cal).getOrDefault("busy", List.of())) {
                    Map<String, Object> m = (Map<String, Object>) b;
                    out.add(new Instant[] {Instant.parse((String) m.get("start")), Instant.parse((String) m.get("end"))});
                }
            }
            return out;
        } catch (RuntimeException e) {
            log.warn("Free/busy lookup failed: {}", e.getMessage());
            return List.of();
        }
    }
}
