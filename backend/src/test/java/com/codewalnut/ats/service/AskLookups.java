package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestComponent;

/** Lets tests outside this package run a lookup the way the AI does. */
@TestComponent
public class AskLookups {

    @Autowired
    private AskService ask;

    public String run(AppUser actor, String name, Map<String, Object> input) {
        return ask.tool(actor, name, input);
    }
}
