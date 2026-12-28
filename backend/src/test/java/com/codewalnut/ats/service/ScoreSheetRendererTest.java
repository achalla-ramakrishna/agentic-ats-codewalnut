package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.bank.CodeReviewGuide;
import com.codewalnut.ats.client.CodeReviewer;
import com.codewalnut.ats.client.CodeReviewer.Ref;
import com.codewalnut.ats.client.CodeReviewer.Status;
import com.codewalnut.ats.client.SubmittedCode.CodeFile;
import com.codewalnut.ats.client.SubmittedCode.Submission;
import com.codewalnut.ats.dto.CodeReviewDtos.Mark;
import com.codewalnut.ats.dto.CodeReviewDtos.MarkStatus;
import com.codewalnut.ats.dto.CodeReviewDtos.Place;
import com.codewalnut.ats.dto.CodeReviewDtos.Score;
import com.codewalnut.ats.dto.CodeReviewDtos.ScoreSheet;
import com.codewalnut.ats.dto.CodeReviewDtos.TestsRun;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

/** ASMT-58, ASMT-59: what the AI says is checked against the code before it becomes a sheet, and the sheet as a PDF. */
class ScoreSheetRendererTest {

    private static final String COMMIT = "0123456789abcdef0123456789abcdef01234567";
    private static final Submission CODE = new Submission("https://github.com/asha/repo", "Pull request 3", COMMIT,
            List.of(new CodeFile("README.md", "one\ntwo"), new CodeFile("backend/src/A b#.java", "class A {}")), List.of(), null, null);
    private static final CodeReviewService.Job JOB = new CodeReviewService.Job(java.util.UUID.randomUUID(), "GREENFIELD", "https://github.com/x/starter", "main",
            "https://github.com/asha/repo/pull/3", 8, null);

    private static CodeReviewer.Sheet sheet(List<CodeReviewer.Check> checks, List<CodeReviewer.Mark> marks, String text, List<Ref> refs) {
        List<CodeReviewer.Point> points = List.of(new CodeReviewer.Point("Queries.", text, refs), new CodeReviewer.Point("Layers", text, refs));
        return new CodeReviewer.Sheet(text, checks, points, List.of(new CodeReviewer.Gap(CodeReviewer.Severity.HIGH, "Paging", text, refs)), points, points,
                List.of(new CodeReviewer.TestEvidence("5 service tests", text, text, CodeReviewer.Proof.REPORTED)), text, points,
                List.of(new CodeReviewer.Action(CodeReviewer.Priority.P0, text, text), new CodeReviewer.Action(CodeReviewer.Priority.P1, text, text)),
                text, List.of(new CodeReviewer.Talk(10, text), new CodeReviewer.Talk(35, text)), marks,
                List.of(new CodeReviewer.AreaReason("backend", "Reason")));
    }

    private static CodeReviewer.Mark mark(String id, CodeReviewer.Judged judged, int points) {
        return new CodeReviewer.Mark(id, judged, points, "Finding", "Gap", List.of(new Ref("README.md", 1), new Ref("made/Up.java", 1)));
    }

    private static List<CodeReviewer.Mark> marks(int each) {
        return CodeReviewGuide.areas("GREENFIELD").stream().flatMap(a -> a.parts().stream()).map(p -> mark(p.id(), CodeReviewer.Judged.YES, each)).toList();
    }

    private static CodeReviewer.Checked nothingWrong() {
        return new CodeReviewer.Checked(List.of(), 0L, 0L);
    }

    @Test
    void theAppAddsUpTheScoreAndKeepsEachSubPointInItsLimit() {
        ScoreSheet s = CodeReviewService.sheet(JOB, CODE, sheet(List.of(), marks(4), "Text", List.of()), nothingWrong());
        assertThat(s.scores()).extracting(Score::points).containsExactly(19, 18, 13, 17, 14);
        assertThat(s.scores()).extracting(Score::reason).containsExactly("", "Reason", "", "", "");
        assertThat(s.score()).isEqualTo(81);
        assertThat(s.most()).isEqualTo(100);
        assertThat(s.standard()).isEqualTo(CodeReviewGuide.STANDARD);
        assertThat(s.marks()).hasSize(23);
        assertThat(s.marks().getFirst()).isEqualTo(new Mark("1.1", "Literal prefix and normalisation", MarkStatus.PARTIAL, 4, 8, "Finding", "Gap",
                List.of(new Place("README.md:1", "https://github.com/asha/repo/blob/" + COMMIT + "/README.md#L1")), null, null));
        assertThat(s.marks().get(4).status()).isEqualTo(MarkStatus.MET);
        ScoreSheet none = CodeReviewService.sheet(JOB, CODE, sheet(List.of(), marks(-5), "Text", List.of()), nothingWrong());
        assertThat(none.score()).isZero();
        assertThat(none.marks()).allMatch(m -> m.status() == MarkStatus.NOT_MET);
    }

    @Test
    void whatCantBeJudgedIsLabelledAndLeavesNoFullScore() {
        List<CodeReviewer.Mark> marks = new java.util.ArrayList<>(marks(9));
        marks.removeIf(m -> List.of("3.1", "3.2", "3.3", "3.4", "5.2", "1.5").contains(m.id()));
        marks.addAll(List.of(mark("3.1", CodeReviewer.Judged.NOT_ASKED, 6), mark("3.2", CodeReviewer.Judged.NOT_ASKED, 0), mark("3.3", CodeReviewer.Judged.NOT_ASKED, 0),
                mark("3.4", CodeReviewer.Judged.NOT_ASKED, 0), mark("5.2", CodeReviewer.Judged.CANT_TELL, 0)));
        ScoreSheet s = CodeReviewService.sheet(JOB, CODE, sheet(List.of(), marks, "Text", List.of()), nothingWrong());
        assertThat(s.scores()).extracting(Score::most).containsExactly(27, 20, 0, 20, 11);
        assertThat(s.score()).isEqualTo(78);
        assertThat(s.most()).isEqualTo(78);
        assertThat(s.marks()).filteredOn(m -> m.id().equals("1.5")).singleElement().satisfies(m -> assertThat(m.status()).isEqualTo(MarkStatus.CANT_TELL));
        assertThat(com.codewalnut.ats.dto.CodeReviewDtos.total(s.score(), s.most())).isEqualTo("78 of 78 points, no full score");
        // An AI that judged nothing made no sheet.
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> CodeReviewService.sheet(JOB, CODE, sheet(List.of(), List.of(), "Text", List.of()), nothingWrong()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void theIndependentCheckCorrectsPointsAndSaysWhatTheyWere() {
        List<CodeReviewer.Mark> marks = new java.util.ArrayList<>(marks(9));
        marks.replaceAll(m -> m.id().equals("5.2") ? mark("5.2", CodeReviewer.Judged.CANT_TELL, 0) : m);
        ScoreSheet s = CodeReviewService.sheet(JOB, CODE, sheet(List.of(), marks, "Text", List.of()), new CodeReviewer.Checked(List.of(
                new CodeReviewer.Correction("1.4", CodeReviewer.Judged.YES, 3, "", "It sorts in memory.", List.of(new Ref("README.md", 2))),
                new CodeReviewer.Correction("1.4", CodeReviewer.Judged.YES, 0, "", "And again.", List.of()),
                new CodeReviewer.Correction("2.1", CodeReviewer.Judged.YES, 50, "", "The name of the class is wrong.", List.of()),
                new CodeReviewer.Correction("5.2", CodeReviewer.Judged.YES, 0, "", "There is no measurement at all.", List.of()),
                new CodeReviewer.Correction("", CodeReviewer.Judged.YES, 0, "Strengths", "Nobody ran it.", null)), 0L, 0L));
        assertThat(s.score()).isEqualTo(100 - 4 - 4);
        assertThat(s.most()).isEqualTo(100);
        assertThat(s.checked()).isTrue();
        Mark order = s.marks().stream().filter(m -> m.id().equals("1.4")).findFirst().orElseThrow();
        assertThat(order).extracting(Mark::points, Mark::was, Mark::correction, Mark::status).containsExactly(3, 7, "It sorts in memory.", MarkStatus.PARTIAL);
        assertThat(order.places()).extracting(Place::label).containsExactly("README.md:1", "README.md:2");
        assertThat(s.marks()).filteredOn(m -> m.id().equals("2.1")).extracting(Mark::points).containsExactly(5);
        assertThat(s.marks()).filteredOn(m -> m.id().equals("5.2")).extracting(Mark::status).containsExactly(MarkStatus.NOT_MET);
        assertThat(s.corrections()).extracting(c -> c.about() + ": " + c.why()).containsExactly("1.4: And again.", "Strengths: Nobody ran it.");
        assertThat(CodeReviewService.sheet(JOB, CODE, sheet(List.of(), marks, "Text", List.of()), null).checked()).isFalse();
    }

    /** Sheets from before the sub-points keep their score and open as before. */
    @Test
    void anEarlierSheetStillOpens() throws Exception {
        ScoreSheet old = new ObjectMapper().readValue("""
                {"assignment":"Greenfield: build from a spec","repoUrl":"https://github.com/asha/repo","workUrl":"https://github.com/asha/repo","what":"Branch main",
                 "commit":"%s","filesRead":12,"notRead":[],"score":74,"summary":"Strong search.","scores":[{"label":"Functional correctness","points":25,"most":30,"reason":"r"}],
                 "checks":[],"strengths":[],"backend":[],"frontend":[],"tests":[{"tests":"5 tests","covers":"c","improve":"i"}],"warnings":[],"plan":[],"pairing":[]}""".formatted(COMMIT),
                ScoreSheet.class);
        assertThat(old.most()).isEqualTo(100);
        assertThat(old.marks()).isEmpty();
        assertThat(old.checked()).isFalse();
        try (PDDocument doc = Loader.loadPDF(new ScoreSheetRenderer().pdf(old, new ScoreSheetRenderer.About("Asha Sample", "Java", Instant.now(), 1, null)))) {
            assertThat(new PDFTextStripper().getText(doc)).contains("74/100", "1 | Functional acceptance", "3 | Pairing").doesNotContain("Scorecard in detail", "Aegis", "Next step");
        }
    }

    @Test
    void everyCriterionIsThereOnceAndOnlyPlacesThatExistAreLinked() {
        List<Ref> refs = List.of(new Ref("README.md", 2), new Ref("README.md", 99), new Ref("made/Up.java", 1), new Ref("backend/src/A b#.java", 0));
        ScoreSheet s = CodeReviewService.sheet(JOB, CODE, sheet(List.of(new CodeReviewer.Check("a2", Status.PARTIAL, "e", "g", refs),
                new CodeReviewer.Check("A2", Status.SUPPORTED, "twice", "", null), new CodeReviewer.Check("Z9", Status.SUPPORTED, "unknown", "", null)), marks(5), "Text", refs), nothingWrong());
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
        byte[] pdf = new ScoreSheetRenderer().pdf(CodeReviewService.sheet(JOB, CODE, sheet(checks, CodeReviewGuide.areas("GREENFIELD").stream().flatMap(a -> a.parts().stream())
                        .map(p -> new CodeReviewer.Mark(p.id(), CodeReviewer.Judged.YES, 3, text, text, List.of(new Ref("README.md", 1)))).toList(), text, List.of(new Ref("README.md", 1))),
                        new CodeReviewer.Checked(List.of(new CodeReviewer.Correction("1.1", CodeReviewer.Judged.YES, 1, "", text, List.of()),
                                new CodeReviewer.Correction("", null, 0, "Use of AI", text, List.of())), 0L, 0L)),
                new ScoreSheetRenderer.About("Asha <Sample>", "Java & React", Instant.parse("2026-12-28T06:00:00Z"), 2,
                        new TestsRun("Mira <Sample>", Instant.parse("2026-12-28T08:00:00Z"), false, text)));
        Files.createDirectories(Path.of("target/score-sheet"));
        Files.write(Path.of("target/score-sheet/long.pdf"), pdf);
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            String all = new PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
            assertThat(all).contains("Asha <Sample> | Java & React | 28 December 2026", "Counts & sorts in <b>memory</b>", "Look at this first",
                    "commits not known", "CODEWALNUT | INTERNAL CANDIDATE REVIEW | 28 DEC 2026", "4 | Pairing and improvement plan", "1 | Scorecard in detail",
                    "Independent check, was 3:", "What the independent check corrected on this sheet", "Tests run by Mira <Sample> on 28 Dec 2026, not all passed");
        }
    }
}
