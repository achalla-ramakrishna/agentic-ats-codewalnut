package com.codewalnut.ats.client;

/** Without an AI key nobody's code is reviewed; people review it as before. */
public class DisabledCodeReviewer implements CodeReviewer {

    @Override
    public boolean enabled() {
        return false;
    }

    @Override
    public Result review(Work work) {
        throw new CalendarException("The AI isn't set up: add ANTHROPIC_API_KEY on Railway.");
    }

    @Override
    public Checked check(Work work, Sheet sheet) {
        throw new CalendarException("The AI isn't set up: add ANTHROPIC_API_KEY on Railway.");
    }
}
