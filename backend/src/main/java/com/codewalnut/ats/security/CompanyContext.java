package com.codewalnut.ats.security;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * Which company the current work belongs to (ADR-0034). Hibernate asks {@link #resolve()} each time it opens a
 * session and limits every company-owned query and load to that company.
 *
 * <ul>
 *   <li>A staff request: the company chosen in the HTTP session (set by {@code CurrentUserService} from the
 *       person's memberships, or by the company switcher). {@link #NONE} when they belong to no company, so they
 *       see no company data.</li>
 *   <li>A request without a chosen company (public pages, candidate and client portals): the home company,
 *       until those pages carry their own company.</li>
 *   <li>Background work (schedulers, async AI work): {@link #ROOT}, every company; rows it creates take the
 *       company it {@linkplain #runAs acts for}.</li>
 * </ul>
 */
@Slf4j
public final class CompanyContext {

    /** All companies: background work and platform lookups. Never stored on a row. */
    public static final UUID ROOT = new UUID(0L, 0L);
    /** No company: matches no row. */
    public static final UUID NONE = new UUID(0L, 1L);

    static final String SESSION_KEY = "ats.companyId";
    /** The session's company, copied to the request once read, so the session store isn't asked again. */
    private static final String REQUEST_KEY = "ats.companyId.request";
    /** Reading the session can itself open a persistence session (the JDBC session store); that one is unscoped. */
    private static final ThreadLocal<Boolean> READING_SESSION = new ThreadLocal<>();
    private static final Object NO_COMPANY = new Object();

    private static final ThreadLocal<UUID> ACTING = new ThreadLocal<>();
    private static volatile UUID home = UUID.fromString("c0de0a1e-0000-4000-8000-000000000001");
    private static volatile boolean strict;

    private CompanyContext() {}

    static void configure(UUID homeCompanyId, boolean strictBackground) {
        home = homeCompanyId;
        strict = strictBackground;
    }

    /** The platform's home company (CodeWalnut): public pages and portals belong to it for now. */
    public static UUID home() {
        return home;
    }

    /** The company Hibernate scopes to right now. */
    public static UUID resolve() {
        UUID acting = ACTING.get();
        if (acting != null) {
            return acting;
        }
        RequestAttributes request = RequestContextHolder.getRequestAttributes();
        if (request == null) {
            return ROOT;
        }
        return selected().orElse(home);
    }

    /** The company chosen in this HTTP session, if any. */
    public static Optional<UUID> selected() {
        RequestAttributes request = RequestContextHolder.getRequestAttributes();
        if (request == null) {
            return Optional.empty();
        }
        Object cached = request.getAttribute(REQUEST_KEY, RequestAttributes.SCOPE_REQUEST);
        if (cached == null) {
            if (Boolean.TRUE.equals(READING_SESSION.get())) {
                return Optional.of(ROOT);
            }
            READING_SESSION.set(true);
            try {
                Object value = request.getAttribute(SESSION_KEY, RequestAttributes.SCOPE_SESSION);
                cached = value instanceof UUID ? value : NO_COMPANY;
            } finally {
                READING_SESSION.remove();
            }
            request.setAttribute(REQUEST_KEY, cached, RequestAttributes.SCOPE_REQUEST);
        }
        return cached instanceof UUID id ? Optional.of(id) : Optional.empty();
    }

    /** Chooses the company for the rest of this HTTP session; does nothing outside a request. */
    public static void select(UUID companyId) {
        RequestAttributes request = RequestContextHolder.getRequestAttributes();
        if (request == null) {
            return;
        }
        request.setAttribute(SESSION_KEY, companyId, RequestAttributes.SCOPE_SESSION);
        request.setAttribute(REQUEST_KEY, companyId, RequestAttributes.SCOPE_REQUEST);
    }

    /** The company of the current request, or empty for none and in background work. */
    public static Optional<UUID> current() {
        UUID id = resolve();
        return ROOT.equals(id) || NONE.equals(id) ? Optional.empty() : Optional.of(id);
    }

    /**
     * Runs work as one company (or {@link #ROOT} for all). Applies to persistence sessions opened inside, so call
     * it outside a transaction.
     */
    public static <T> T runAs(UUID companyId, Supplier<T> work) {
        UUID previous = ACTING.get();
        ACTING.set(companyId);
        try {
            return work.get();
        } finally {
            if (previous == null) {
                ACTING.remove();
            } else {
                ACTING.set(previous);
            }
        }
    }

    public static void runAs(UUID companyId, Runnable work) {
        runAs(companyId, () -> {
            work.run();
            return null;
        });
    }

    /** Refuses a loaded row that belongs to another company than the one being worked in. */
    public static void checkVisible(UUID rowCompanyId) {
        UUID id = resolve();
        if (!ROOT.equals(id) && !id.equals(rowCompanyId)) {
            throw new OtherCompanyException();
        }
    }

    /** The company a new row belongs to. */
    public static UUID forNewRow() {
        UUID id = resolve();
        if (NONE.equals(id)) {
            throw new IllegalStateException("No company chosen; nothing can be saved");
        }
        if (ROOT.equals(id)) {
            if (strict) {
                throw new IllegalStateException("Background work saved a row without saying which company it acts for");
            }
            log.warn("Background work saved a row without a company; using the home company");
            return home;
        }
        return id;
    }
}
