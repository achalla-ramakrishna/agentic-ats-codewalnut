package com.codewalnut.ats.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.codewalnut.ats.client.SubmittedCode.CodeFile;
import com.codewalnut.ats.client.SubmittedCode.NotReadable;
import com.codewalnut.ats.client.SubmittedCode.Submission;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** ASMT-58: reading a candidate's repository, against a stand-in for GitHub. */
class GitHubCodeTest {

    private static final String A = "a".repeat(40);
    private static final String B = "b".repeat(40);
    private static final String SITE = "https://github.com";
    private static final String FILES = "https://codeload.github.com";
    private static final String API = "https://api.github.com";
    private static final List<CodeFile> STARTER = List.of(new CodeFile("README.md", "# Starter\n"), new CodeFile("docs/SPEC.md", "The task\n"));

    private MockRestServiceServer site;
    private MockRestServiceServer files;
    private MockRestServiceServer api;
    private GitHubCode code;

    @BeforeEach
    void setUp() {
        RestClient.Builder s = RestClient.builder().baseUrl(SITE);
        RestClient.Builder f = RestClient.builder().baseUrl(FILES);
        RestClient.Builder a = RestClient.builder().baseUrl(API);
        site = MockRestServiceServer.bindTo(s).build();
        files = MockRestServiceServer.bindTo(f).build();
        api = MockRestServiceServer.bindTo(a).build();
        code = new GitHubCode(s.build(), f.build(), a.build());
    }

    /** Pairs of path and text, in the folder GitHub puts them in. */
    private static byte[] zip(String... pathsAndTexts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (int i = 0; i < pathsAndTexts.length; i += 2) {
                zip.putNextEntry(new ZipEntry("repo-1/" + pathsAndTexts[i]));
                zip.write(pathsAndTexts[i + 1].getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return out.toByteArray();
    }

    private void refs(String body) {
        site.expect(requestTo(SITE + "/asha/repo/info/refs?service=git-upload-pack"))
                .andRespond(withSuccess("001e# service=git-upload-pack\n0000015b" + body, MediaType.APPLICATION_OCTET_STREAM));
    }

    private void holds(String commit, byte[] zip) {
        files.expect(requestTo(FILES + "/asha/repo/zip/" + commit)).andRespond(withSuccess(zip, MediaType.APPLICATION_OCTET_STREAM));
    }

    private void apiSays(String commit, String commits, String checks) {
        api.expect(requestTo(API + "/repos/asha/repo/commits?per_page=100&sha=" + commit)).andRespond(withSuccess(commits, MediaType.APPLICATION_JSON));
        api.expect(requestTo(API + "/repos/asha/repo/commits/" + commit + "/check-runs?per_page=50")).andRespond(withSuccess(checks, MediaType.APPLICATION_JSON));
    }

    private void noApi() {
        api.expect(org.springframework.test.web.client.ExpectedCount.twice(), r -> {}).andRespond(withStatus(HttpStatus.FORBIDDEN));
    }

    @Test
    void readsExactlyThePullRequestsVersionWithItsCommitsAndChecks() {
        refs(A + " HEAD\0symref=HEAD:refs/heads/main\n003f" + A + " refs/heads/main\n003f" + B + " refs/pull/3/head\n0000");
        holds(B, zip("README.md", "# Mine\r\nRun it\r\n", "backend/src/Search.java", "class Search {}\n"));
        apiSays(B, "[{\"commit\":{\"message\":\"Add search\\n\\nmore\",\"committer\":{\"date\":\"2026-12-20T10:00:00Z\"}}}]",
                "{\"check_runs\":[{\"name\":\"build\",\"conclusion\":\"failure\"}]}");

        Submission s = code.read("https://github.com/asha/repo/pull/3/", STARTER);

        assertThat(s.repoUrl()).isEqualTo("https://github.com/asha/repo");
        assertThat(s.what()).isEqualTo("Pull request 3");
        assertThat(s.commit()).isEqualTo(B);
        assertThat(s.files()).containsExactly(new CodeFile("README.md", "# Mine\nRun it\n"), new CodeFile("backend/src/Search.java", "class Search {}\n"));
        assertThat(s.history()).extracting(SubmittedCode.Commit::message).containsExactly("Add search");
        assertThat(s.checks()).isEqualTo("build: failure");
        site.verify();
        files.verify();
        api.verify();
    }

    /** Newer repositories name their versions with 64 characters instead of 40; a name cut short finds nothing. */
    @Test
    void readsRepositoriesWithLongerVersionNumbers() {
        String main = "1a2b".repeat(16);
        String work = "c3d4".repeat(16);
        refs(main + " HEAD\0symref=HEAD:refs/heads/main object-format=sha256\n0057" + main + " refs/heads/main\n0057" + work + " refs/pull/4/head\n0000");
        holds(main, zip("README.md", "# Starter\n"));
        holds(work, zip("README.md", "# Mine\n", "src/App.tsx", "export const App = 1\n"));
        apiSays(work, "[]", "{\"check_runs\":[]}");

        Submission s = code.read("https://github.com/asha/repo", STARTER);

        assertThat(s.what()).isEqualTo("Pull request 4");
        assertThat(s.commit()).isEqualTo(work);
        files.verify();
        api.verify();
    }

    /** Some people push their work to another branch and leave main as they got it. */
    @Test
    void withOnlyARepositoryItReadsTheBranchThatHoldsTheWork() {
        refs(A + " HEAD\0symref=HEAD:refs/heads/main\n003f" + A + " refs/heads/main\n003f" + B + " refs/heads/solution\n0000");
        holds(A, zip("README.md", "# Starter\n", "docs/SPEC.md", "The task\n"));
        holds(B, zip("README.md", "# Starter\n", "docs/SPEC.md", "The task\n", "src/App.tsx", "export const App = 1\n"));
        noApi();

        Submission s = code.read("https://github.com/asha/repo.git", STARTER);

        assertThat(s.what()).isEqualTo("Branch solution");
        assertThat(s.commit()).isEqualTo(B);
        // GitHub's hourly limit on its API doesn't stop a review.
        assertThat(s.history()).isNull();
        assertThat(s.checks()).isNull();
    }

    @Test
    void leavesOutWhatTheyDidNotWriteAndNeverOpensPasswords() {
        refs(A + " HEAD\0symref=HEAD:refs/heads/main\n003f" + A + " refs/heads/main\n0000");
        holds(A, zip("README.md", "Mine\n", "frontend/node_modules/react/index.js", "react", "frontend/node_modules/vite/index.js", "vite",
                "backend/target/app.txt", "built", "package-lock.json", "{}", ".env", "SECRET=do-not-read", "docs/shot.png", "png",
                "data.unknown", "a\0b", "backend/src/main/java/com/x/build/Plan.java", "class Plan {}\n"));
        noApi();

        Submission s = code.read("https://github.com/asha/repo", STARTER);

        // A package that happens to be called "build" is the candidate's own.
        assertThat(s.files()).extracting(CodeFile::path).containsExactly("README.md", "backend/src/main/java/com/x/build/Plan.java");
        assertThat(s.notRead()).containsExactly(".env (may hold passwords, so it was not opened)",
                "backend/target/ (1 file, installed or built, not written by the candidate)",
                "frontend/node_modules/ (2 files, installed or built, not written by the candidate)", "2 pictures or other files that aren't text");
        assertThat(s.toString()).doesNotContain("do-not-read");
    }

    @Test
    void saysWhatDidNotFitInOneReview() {
        String big = "x".repeat(GitHubCode.MOST_PER_FILE);
        String[] all = new String[2 * 8];
        for (int i = 0; i < 7; i++) {
            all[2 * i] = "data/part" + i + ".json";
            all[2 * i + 1] = big;
        }
        all[14] = "src/Search.java";
        all[15] = "class Search {}\n";
        refs(A + " HEAD\0symref=HEAD:refs/heads/main\n003f" + A + " refs/heads/main\n0000");
        holds(A, zip(all));
        noApi();

        Submission s = code.read("https://github.com/asha/repo", STARTER);

        // Code comes before data, so it is never the part that is dropped.
        assertThat(s.files()).extracting(CodeFile::path).contains("src/Search.java").hasSize(6);
        assertThat(s.notRead()).containsExactly("data/part5.json (the work is larger than one review can hold)", "data/part6.json (the work is larger than one review can hold)");
    }

    @Test
    void saysPlainlyWhyWorkCantBeRead() {
        site.expect(requestTo(SITE + "/asha/repo/info/refs?service=git-upload-pack")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        assertThatThrownBy(() -> code.read("https://github.com/asha/repo/pull/3", STARTER)).isInstanceOf(NotReadable.class).hasMessageContaining("private");

        site.reset();
        refs(A + " HEAD\0symref=HEAD:refs/heads/main\n003f" + A + " refs/heads/main\n0000");
        assertThatThrownBy(() -> code.read("https://github.com/asha/repo/pull/9", STARTER)).isInstanceOf(NotReadable.class)
                .hasMessageContaining("no pull request 9");

        site.reset();
        refs("0000000000000000000000000000000000000000 capabilities^{}\0\n0000");
        assertThatThrownBy(() -> code.read("https://github.com/asha/repo", STARTER)).isInstanceOf(NotReadable.class).hasMessageContaining("empty");

        site.reset();
        site.expect(requestTo(SITE + "/asha/repo/info/refs?service=git-upload-pack")).andRespond(withStatus(HttpStatus.MOVED_PERMANENTLY));
        assertThatThrownBy(() -> code.read("https://github.com/asha/repo", STARTER)).isInstanceOf(NotReadable.class).hasMessageContaining("renamed or moved");

        site.reset();
        site.expect(requestTo(SITE + "/asha/repo/info/refs?service=git-upload-pack")).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        assertThatThrownBy(() -> code.read("https://github.com/asha/repo", STARTER)).isInstanceOf(NotReadable.class).hasMessageContaining("Try again");
    }

    /** No request leaves for any other address: the stand-ins would refuse it. */
    @Test
    void onlyLinksToGitHubAreFollowed() {
        for (String url : List.of("https://github.com.evil.example/a/b", "http://github.com/a/b", "https://github.com@evil.example/a/b", "https://github.com/a/b/../../c",
                "https://localhost/a/b", "file:///etc/passwd", "https://github.com/a/b/tree/main")) {
            assertThatThrownBy(() -> code.read(url, STARTER)).as(url).isInstanceOf(NotReadable.class).hasMessageContaining("Only a pull request or repository on GitHub");
        }
    }

    @Test
    void readsOurStarterAtTheVersionTheyWereGiven() {
        files.expect(requestTo(FILES + "/codewalnut/starter/zip/v1.0")).andRespond(withSuccess(zip("docs/SPEC.md", "The task\n"), MediaType.APPLICATION_OCTET_STREAM));
        assertThat(code.starter("https://github.com/codewalnut/starter", "v1.0")).containsExactly(new CodeFile("docs/SPEC.md", "The task\n"));
    }
}
