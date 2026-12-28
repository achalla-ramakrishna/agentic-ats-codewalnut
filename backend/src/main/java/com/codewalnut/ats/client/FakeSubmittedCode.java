package com.codewalnut.ats.client;

import java.time.Instant;
import java.util.List;

/** Development, the demo and tests: made-up code. A link with "private" in it can't be read, like a private repository. */
public class FakeSubmittedCode implements SubmittedCode {

    @Override
    public List<CodeFile> starter(String repoUrl, String revision) {
        return List.of(new CodeFile("README.md", "# Starter\n"));
    }

    @Override
    public Submission read(String url, List<CodeFile> starter) {
        if (url.contains("private")) {
            throw new NotReadable("The repository is private or doesn't exist any more. Ask the candidate to make it public, then try again.");
        }
        return new Submission(url.replaceAll("/pull/\\d+/?$", ""), url.contains("/pull/") ? "Pull request " + url.replaceAll(".*/pull/(\\d+)/?$", "$1") : "Branch main",
                "0123456789abcdef0123456789abcdef01234567",
                List.of(new CodeFile("README.md", "# Starter\nHow to run it\n"), new CodeFile("src/Search.java", "class Search {\n}\n")),
                List.of("node_modules/ (12 files, installed or built, not written by the candidate)"),
                List.of(new Commit(Instant.parse("2026-12-20T10:00:00Z"), "Search")), null);
    }
}
