package com.codewalnut.ats.domain;

import java.util.EnumSet;
import java.util.Set;

/** OFR-10: HR writes the offer, Finance approves it, HR sends it, the candidate answers. */
public enum OfferStatus {
    DRAFT("Draft"),
    WITH_FINANCE("With Finance"),
    SENT_BACK("Sent back by Finance"),
    APPROVED("Approved, not sent yet"),
    SENT("Sent to the candidate"),
    ACCEPTED("Accepted"),
    DECLINED("Declined"),
    WITHDRAWN("Withdrawn");

    /** HR may still change it; changing an approved offer sends it back to Finance. */
    public static final Set<OfferStatus> EDITABLE = EnumSet.of(DRAFT, SENT_BACK, APPROVED);
    /** Not with the candidate yet. */
    public static final Set<OfferStatus> UNSENT = EnumSet.of(DRAFT, WITH_FINANCE, SENT_BACK, APPROVED);
    /** A new offer can be made after these. */
    public static final Set<OfferStatus> OVER = EnumSet.of(DECLINED, WITHDRAWN);

    private final String label;

    OfferStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
