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
        List<Point> points = List.of(new Point("Example observation", "This is an example sheet from the demo, not a review of this code.", List.of(first)));
        return new Result(new Sheet("Example sheet: clear structure and a working search. The interview should settle how it was tested.", checks, points, points, points,
                List.of(new TestEvidence("3 example tests", "The main search.", "Wrong input and paging.")), "Example: the work log names two suggestions they changed.",
                List.of(), List.of(new Action(Priority.P1, "Test wrong input over HTTP.", "A test that fails without the check."),
                        new Action(Priority.P2, "Measure the search.", "Database statistics for a common word.")),
                List.of(new Talk(10, "What was done and what was left out, and why."), new Talk(35, "Change the search together and test it.")),
                CodeReviewGuide.areas(work.template()).stream().map(a -> new AreaScore(a.key(), a.points() * 7 / 10, "Example reason for " + a.label().toLowerCase() + "."))
                        .toList()), "example", 0L, 0L);
    }
}
