package com.codewalnut.ats.client;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * INT-55: who joined a Google Meet call, as the connected account may see it (scope {@code meetings.space.readonly}), run inside
 * {@code GoogleAccess.actingAs}. Google keeps this for 30 days.
 */
public interface MeetRecords {

    /** One person in the call, with the name they joined under and how long they stayed. */
    record Person(String name, Duration stayed) {}

    /**
     * Everyone who joined the call with this Meet link between the two times; empty when Google has no record of such a call.
     * Throws CalendarNotConnectedException when the account doesn't allow it.
     */
    List<Person> joined(String meetLink, Instant from, Instant to);
}
