package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.bank.CodeReviewGuide;
import com.codewalnut.ats.client.CodeReviewer;
import com.codewalnut.ats.client.CodeReviewer.Ref;
import com.codewalnut.ats.client.CodeReviewer.Status;
import com.codewalnut.ats.client.SubmittedCode.CodeFile;
import com.codewalnut.ats.client.SubmittedCode.Submission;
import com.codewalnut.ats.dto.CodeReviewDtos.Place;
import com.codewalnut.ats.dto.CodeReviewDtos.Score;
import com.codewalnut.ats.dto.CodeReviewDtos.ScoreSheet;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

/** ASMT-58: what the AI says is checked against the code before it becomes a sheet, and the sheet as a PDF. */
class ScoreSheetRendererTest {

    private static final String COMMIT = "0123456789abcdef0123456789abcdef01234567";
    private static final Submission CODE = new Submission("https://github.com/asha/repo", "Pull request 3", COMMIT,
            List.of(new CodeFile("README.md", "one\ntwo"), new CodeFile("backend/src/A b#.java", "class A {}")), List.of(), null, null);
    private static final CodeReviewService.Job JOB = new CodeReviewService.Job(java.util.UUID.randomUUID(), "GREENFIELD", "https://github.com/x/starter", "main",
            "https://github.com/asha/repo/pull/3", 8, null);

    private static CodeReviewer.Sheet sheet(List<CodeReviewer.Check> checks, List<CodeReviewer.AreaScore> scores, String text, List<Ref> refs) {
        List<CodeReviewer.Point> points = List.of(new CodeReviewer.Point("Queries.", text, refs), new CodeReviewer.Point("Layers", text, refs));
        return new CodeReviewer.Sheet(text, checks, points, points, points, List.of(new CodeReviewer.TestEvidence("5 service tests", text, text)), text, points,
                List.of(new CodeReviewer.Action(CodeReviewer.Priority.P0, text, text), new CodeReviewer.Action(CodeReviewer.Priority.P1, text, text)),
                List.of(new CodeReviewer.Talk(10, text), new CodeReviewer.Talk(35, text)), scores);
    }

    private static List<CodeReviewer.AreaScore> scores(int each) {
        return CodeReviewGuide.areas("GREENFIELD").stream().map(a -> new CodeReviewer.AreaScore(a.key().toLowerCase(), each, "Reason")).toList();
    }

    @Test
    void theAppAddsUpTheScoreAndKeepsEachAreaInItsLimit() {
        ScoreSheet s = CodeReviewService.sheet(JOB, CODE, sheet(List.of(), scores(18), "Text", List.of()));
        assertThat(s.scores()).extracting(Score::points).containsExactly(18, 18, 15, 18, 15);
        assertThat(s.score()).isEqualTo(84);
        assertThat(CodeReviewService.sheet(JOB, CODE, sheet(List.of(), scores(-5), "Text", List.of())).score()).isZero();
        // Without a score for every area there is no sheet.
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> CodeReviewService.sheet(JOB, CODE, sheet(List.of(), scores(5).subList(0, 4), "Text", List.of())))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void everyCriterionIsThereOnceAndOnlyPlacesThatExistAreLinked() {
        List<Ref> refs = List.of(new Ref("README.md", 2), new Ref("README.md", 99), new Ref("made/Up.java", 1), new Ref("backend/src/A b#.java", 0));
        ScoreSheet s = CodeReviewService.sheet(JOB, CODE, sheet(List.of(new CodeReviewer.Check("a2", Status.PARTIAL, "e", "g", refs),
                new CodeReviewer.Check("A2", Status.SUPPORTED, "twice", "", null), new CodeReviewer.Check("Z9", Status.SUPPORTED, "unknown", "", null)), scores(5), "Text", refs));
        assertThat(s.checks()).extracting(c -> c.id()).containsExactly("A1", "A2", "A3", "A4", "A5", "A6", "A7", "A8", "A9", "A10");
        assertThat(s.checks().get(0).status()).isEqualTo(Status.CANT_TELL);
        assertThat(s.checks().get(1).status()).isEqualTo(Status.PARTIAL);
        String at = "https://github.com/asha/repo/blob/" + COMMIT + "/";
        assertThat(s.checks().get(1).places()).containsExactly(new Place("README.md:2", at + "README.md#L2"), new Place("README.md", at + "README.md"),
                new Place("A b#.java", at + "backend/src/A%20b%23.java"));
    }

    @Test
    void printsLongAndHostileTextWithoutBreakingThePage() throws Exception {
        String text = "Counts & sorts in <b>memory</b> \u0001\uD83D\uDE80 for \"every\" page. ".repeat(6);
        List<CodeReviewer.Check> checks = CodeReviewGuide.criteria("GREENFIELD").stream()
                .map(c -> new CodeReviewer.Check(c.id(), Status.PARTIAL, text, text, List.of(new Ref("README.md", 1), new Ref("backend/src/A b#.java", 1)))).toList();
        byte[] pdf = new ScoreSheetRenderer().pdf(CodeReviewService.sheet(JOB, CODE, sheet(checks, scores(15), text, List.of(new Ref("README.md", 1)))),
                new ScoreSheetRenderer.About("Asha <Sample>", "Java & React", Instant.parse("2026-12-28T06:00:00Z")));
        Files.createDirectories(Path.of("target/score-sheet"));
        Files.write(Path.of("target/score-sheet/long.pdf"), pdf);
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            String all = new PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
            assertThat(all).contains("Asha <Sample> | Java & React | 28 December 2026", "Counts & sorts in <b>memory</b>", "Look at this first",
                    "commits not known", "CODEWALNUT | INTERNAL CANDIDATE REVIEW | 28 DEC 2026", "3 | Pairing and improvement plan");
        }
    }
}
