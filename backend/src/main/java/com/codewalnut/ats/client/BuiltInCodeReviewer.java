package com.codewalnut.ats.client;

import com.codewalnut.ats.bank.CodeReviewGuide;
import com.codewalnut.ats.client.SubmittedCode.CodeFile;
import java.util.List;

/** Development and the demo: an example sheet, so the page and the PDF can be tried without an AI key. It judges nothing. */
public class BuiltInCodeReviewer implements CodeReviewer {

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public Result review(Work work) {
        List<CodeFile> files = work.submission().files();
        Ref first = new Ref(files.getFirst().path(), 1);
        Ref wrong = new Ref("src/NotThere.java", 12);
        List<Check> checks = CodeReviewGuide.criteria(work.template()).stream().map(c -> new Check(c.id(),
                c.id().endsWith("10") ? Status.MISSING : c.id().endsWith("8") ? Status.PARTIAL : Status.SUPPORTED,
                "Example: the request is checked and the database query filters by it.",
                c.id().endsWith("8") ? "Example: no measured result." : "", List.of(first, wrong))).toList();
        // "No frontend" in the note shows what a sheet without a full score looks like.
        boolean noPages = work.note() != null && work.note().toLowerCase().contains("no frontend");
        List<Mark> marks = CodeReviewGuide.areas(work.template()).stream().flatMap(a -> a.parts().stream()).map(p -> noPages && p.id().startsWith("3.")
                ? new Mark(p.id(), Judged.NOT_ASKED, 0, "", "Example: the candidate wasn't asked for pages.", List.of()) : new Mark(p.id(), Judged.YES,
                p.id().endsWith(".4") ? 0 : p.points(), "Example: seen in the code.", p.id().endsWith(".4") ? "Example: not there yet." : "", List.of(first, wrong))).toList();
        List<Point> points = List.of(new Point("Example observation", "This is an example sheet from the demo, not a review of this code.", List.of(first)));
        return new Result(new Sheet("Example sheet: clear structure and a working search. The interview should settle how it was tested.", checks, points,
                List.of(new Gap(Severity.HIGH, "Example gap", "Wrong input is never tested, so a broken check would go unseen.", List.of(first))), points, points,
                List.of(new TestEvidence("3 example tests", "The main search.", "Wrong input and paging.", Proof.REPORTED)),
                "Example: the work log names two suggestions they changed.",
                List.of(new Point("Example warning", "One commit removes a test. See whether anything useful was lost.", List.of(first))), List.of(new Action(Priority.P1, "Test wrong input over HTTP.", "A test that fails without the check."),
                        new Action(Priority.P2, "Measure the search.", "Database statistics for a common word.")),
                "Have the candidate run the tests while you watch.",
                List.of(new Talk(10, "What was done and what was left out, and why."), new Talk(35, "Change the search together and test it.")),
                marks, CodeReviewGuide.areas(work.template()).stream().map(a -> new AreaReason(a.key(), "Example reason for " + a.label().toLowerCase() + ".")).toList()),
                "example", 0L, 0L);
    }

    @Override
    public Checked check(Work work, Sheet sheet) {
        return new Checked(List.of(new Correction("1.1", Judged.YES, 6, "", "Example: one special character isn't taken literally.",
                List.of(new Ref(work.submission().files().getFirst().path(), 1)))), 0L, 0L);
    }
}
