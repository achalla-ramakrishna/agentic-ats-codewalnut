package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** PIPE-63: an answer in the PDF looks like it does on the page, and nothing in it can become markup. */
class MarkdownHtmlTest {

    private static String html(String text) {
        return MarkdownHtml.of(text, ScoreSheetRenderer::esc, "https://ats.example/");
    }

    @Test
    void listsTablesHeadingsAndLinks() {
        assertThat(html("## Now\n**Asha** waits:\n\n- [Asha](/candidates/a1), _booked_\n- Ravi"))
                .isEqualTo("<h2>Now</h2><p><b>Asha</b> waits:</p><ul><li><a href=\"https://ats.example/candidates/a1\">Asha</a>, booked</li><li>Ravi</li></ul>");
        assertThat(html("1. One\n2. Two")).isEqualTo("<ol><li>One</li><li>Two</li></ol>");
        assertThat(html("| Name | Score |\n|---|---|\n| Asha | 88 |"))
                .isEqualTo("<table class=\"grid\"><tr><th>Name</th><th>Score</th></tr><tr><td>Asha</td><td>88</td></tr></table>");
        assertThat(html("| not a table |")).contains("| not a table |");
    }

    @Test
    void neverPassesOnMarkupOrOddLinks() {
        assertThat(html("<img src=x> [open](javascript:alert) [away](//evil.example)")).doesNotContain("<img", "href", "javascript").contains("open", "away");
    }
}
