package com.codewalnut.ats.dto;

import java.util.List;

/** PIPE-56: what waits for the signed-in person, for their Home page. */
public final class HomeDtos {

    private HomeDtos() {}

    /** link: a page in ATS Grove; action: the words on its button. */
    public record Todo(String title, String detail, String link, String action) {}

    /** total: how many there are; items: the first few. more: the page with all of them. */
    public record Group(String kind, String title, int total, List<Todo> items, String more) {}

    public record Home(List<Group> groups) {}
}
