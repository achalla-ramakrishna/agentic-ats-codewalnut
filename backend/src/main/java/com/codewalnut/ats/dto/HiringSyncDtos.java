package com.codewalnut.ats.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** PIPE-60: the app keeping itself up to date from the connected Google account. */
public final class HiringSyncDtos {

    private HiringSyncDtos() {}

    /** applicationId: whose page it is on; null when it is about several people or someone we couldn't match. */
    public record Change(String kind, String text, UUID applicationId, Instant at) {

        public static Change of(String kind, String text, UUID applicationId) {
            return new Change(kind, text.length() > 300 ? text.substring(0, 299) + "…" : text, applicationId, Instant.now());
        }
    }

    /**
     * available: Google is set up, so an account can be connected; readsMail, seesMeets: what the account allows; problem: what the
     * last check couldn't read; changes: what the checks of the last day changed, newest first.
     */
    public record SyncState(boolean available, boolean connected, String account, boolean readsMail, boolean seesMeets, boolean running,
            Instant checkedAt, String problem, List<Change> changes, int totalChanges) {}
}
