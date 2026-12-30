package com.codewalnut.ats.client;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Stand-in Google Meet records for dev, demo and tests. */
public class FakeMeetRecords implements MeetRecords {

    private final Map<String, List<Person>> calls = new ConcurrentHashMap<>();

    @Override
    public List<Person> joined(String meetLink, Instant from, Instant to) {
        return calls.getOrDefault(meetLink, List.of());
    }

    public void held(String meetLink, Person... people) {
        calls.put(meetLink, List.of(people));
    }
}
