package com.codewalnut.ats.client;

import java.time.Instant;
import java.util.List;

/** ASMT-58: reads the code a candidate handed in. It is only read as text: nothing of it is ever stored on disk, built or run. */
public interface SubmittedCode {

    record CodeFile(String path, String text) {}

    record Commit(Instant at, String message) {}

    /**
     * repoUrl: the repository's page, e.g. https://github.com/them/repo. what: "Pull request 3" or "Branch main". commit: the exact
     * version read. notRead: what was left out and why. history: newest first, at most 100, null when it couldn't be read. checks: what
     * GitHub's own checks say about this version; null: none, or unknown.
     */
    record Submission(String repoUrl, String what, String commit, List<CodeFile> files, List<String> notRead, List<Commit> history, String checks) {}

    /** The code can't be read; the message says why, for the hiring team. */
    class NotReadable extends RuntimeException {
        public NotReadable(String message) {
            super(message);
        }
    }

    /** The candidate has to open their repository, or send another link, before anyone can read it. */
    class NoAccess extends NotReadable {
        public NoAccess(String message) {
            super(message);
        }
    }

    /** The repository candidates start from, at the version they were given. */
    List<CodeFile> starter(String repoUrl, String revision);

    /** What a pull request or repository link holds now. With only a repository, the branch where most was built on the starter. */
    Submission read(String url, List<CodeFile> starter);
}
