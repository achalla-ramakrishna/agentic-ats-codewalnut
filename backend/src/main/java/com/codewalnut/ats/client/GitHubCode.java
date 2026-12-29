package com.codewalnut.ats.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * ASMT-58: public repositories on GitHub. The branches come from the address git itself uses and the files from GitHub's zip download,
 * which have no hourly limit; commit messages and check results come from its API, which has one, so they are a bonus. Only GitHub's own
 * addresses are ever called, whatever the link says.
 */
@Slf4j
public class GitHubCode implements SubmittedCode {

    static final Pattern LINK = Pattern.compile("(?i)https://(?:www\\.)?github\\.com/([\\w.-]+)/([\\w.-]+?)(?:\\.git)?(?:/pull/(\\d+))?/?");
    /** A version's name has 40 characters, or 64 in newer repositories; four more that say how long the line is stand right before it. */
    private static final Pattern REF = Pattern.compile("([0-9a-f]{64}|[0-9a-f]{40}) (refs/(?:heads|pull)/\\S+)");
    private static final Pattern HEAD = Pattern.compile("symref=HEAD:refs/heads/(\\S+)");

    /** One review holds about this much code (300,000 to 400,000 tokens); the assignment itself is a twentieth of it. */
    static final int MOST_TEXT = 1_200_000;
    static final int MOST_PER_FILE = 200_000;
    static final long MOST_BYTES = 40_000_000;
    static final int MOST_ENTRIES = 60_000;
    /** Branches compared when someone handed in a repository without saying which one holds the work. */
    static final int MOST_BRANCHES = 5;

    private static final Set<String> OTHER_PEOPLES = Set.of("node_modules", "target", "build", "dist", "out", "bin", ".git", ".idea", ".vscode", ".gradle",
            ".mvn", ".next", ".cache", "coverage", "playwright-report", "test-results", "__pycache__", "venv", ".venv", "__MACOSX", "vendor");
    private static final Set<String> GENERATED = Set.of("package-lock.json", "yarn.lock", "pnpm-lock.yaml", "mvnw", "mvnw.cmd", "gradlew", "gradlew.bat",
            ".DS_Store");
    private static final Pattern NOT_TEXT = Pattern.compile("(?i).*\\.(png|jpe?g|gif|webp|ico|svg|pdf|docx?|xlsx?|pptx?|zip|gz|tar|7z|rar|jar|war|class|exe|dll|so"
            + "|mp4|mov|webm|mp3|wav|woff2?|ttf|eot|otf|db|sqlite|bson|map)|.*\\.min\\.(js|css)");
    private static final Pattern SECRETS = Pattern.compile("(?i)(.*/)?(\\.env(\\..+)?|.*\\.(pem|key|p12|jks|keystore))");

    private final RestClient site;
    private final RestClient files;
    private final RestClient api;

    /** site: github.com; files: codeload.github.com; api: api.github.com. */
    public GitHubCode(RestClient site, RestClient files, RestClient api) {
        this.site = site;
        this.files = files;
        this.api = api;
    }

    private record Repo(String owner, String name) {
        String url() {
            return "https://github.com/" + owner + "/" + name;
        }
    }

    private record Read(List<CodeFile> files, List<String> notRead) {}

    @Override
    public List<CodeFile> starter(String repoUrl, String revision) {
        Repo repo = repo(match(repoUrl));
        String version = revision == null || !revision.matches("[A-Za-z0-9._/-]{1,100}") ? "main" : revision;
        try {
            return download(repo, version).files();
        } catch (NotReadable e) {
            throw new NotReadable("Our own starter repository couldn't be read, so there is nothing to compare the work with. Try again in a few minutes.");
        }
    }

    @Override
    public Submission read(String url, List<CodeFile> starter) {
        Matcher link = match(url);
        Repo repo = repo(link);
        String refs = refs(repo);
        Map<String, String> all = new LinkedHashMap<>();
        Matcher m = REF.matcher(refs);
        while (m.find()) {
            all.put(m.group(2), m.group(1));
        }
        if (link.group(3) != null) {
            String commit = all.get("refs/pull/" + link.group(3) + "/head");
            if (commit == null) {
                throw new NoAccess("There is no pull request " + link.group(3) + " in this repository. Check the link with the candidate.");
            }
            return submission(repo, "Pull request " + link.group(3), commit, download(repo, commit));
        }
        Matcher head = HEAD.matcher(refs);
        String main = head.find() ? head.group(1) : "main";
        // Commits to compare, by the name a person knows them by: the main branch, one called solution, open work, then the others.
        Map<String, String> places = new LinkedHashMap<>();
        if (all.containsKey("refs/heads/" + main)) {
            places.put(all.get("refs/heads/" + main), "Branch " + main);
        }
        all.entrySet().stream().sorted(Comparator.comparingInt(e -> e.getKey().toLowerCase(Locale.ROOT).contains("solution") ? 0
                : e.getKey().startsWith("refs/pull/") ? 1 : 2)).forEach(e -> {
            String ref = e.getKey();
            if (ref.startsWith("refs/heads/")) {
                places.putIfAbsent(e.getValue(), "Branch " + ref.substring("refs/heads/".length()));
            } else if (ref.endsWith("/head")) {
                places.putIfAbsent(e.getValue(), "Pull request " + ref.split("/")[2]);
            }
        });
        if (places.isEmpty()) {
            throw new NotReadable("The repository is empty. Ask the candidate to push their work.");
        }
        Map<String, String> given = starter.stream().collect(Collectors.toMap(CodeFile::path, f -> f.text().strip(), (a, b) -> a));
        String best = null;
        Read bestRead = null;
        long most = -1;
        for (String commit : places.keySet().stream().limit(MOST_BRANCHES).toList()) {
            Read r = download(repo, commit);
            long own = r.files().stream().filter(f -> !f.text().strip().equals(given.get(f.path()))).mapToLong(f -> f.text().length()).sum();
            if (own > most) {
                most = own;
                best = commit;
                bestRead = r;
            }
        }
        return submission(repo, places.get(best), best, bestRead);
    }

    private Submission submission(Repo repo, String what, String commit, Read read) {
        if (read.files().isEmpty()) {
            throw new NotReadable("There is no code in this repository yet. Ask the candidate to push their work.");
        }
        return new Submission(repo.url(), what, commit, read.files(), read.notRead(), history(repo, commit), checks(repo, commit));
    }

    private static Matcher match(String url) {
        Matcher m = LINK.matcher(url == null ? "" : url.strip());
        if (!m.matches()) {
            throw new NoAccess("Only a pull request or repository on GitHub can be read. Ask the candidate for that link.");
        }
        return m;
    }

    private static Repo repo(Matcher m) {
        return new Repo(m.group(1), m.group(2));
    }

    private String refs(Repo repo) {
        try {
            return site.get().uri("/{owner}/{repo}/info/refs?service=git-upload-pack", repo.owner(), repo.name()).exchange((q, r) -> {
                refuse(r.getStatusCode());
                return new String(new Limited(r.getBody()).readAllBytes(), StandardCharsets.UTF_8);
            });
        } catch (RestClientException e) {
            throw unreachable(e);
        }
    }

    private static void refuse(HttpStatusCode status) {
        if (status.value() == 401 || status.value() == 403 || status.value() == 404) {
            throw new NoAccess("The repository is private or doesn't exist any more. Ask the candidate to make it public, then try again.");
        }
        // Not followed: only the address that was handed in is read.
        if (status.is3xxRedirection()) {
            throw new NoAccess("The repository was renamed or moved. Open the link to see its new address, and ask the candidate to send that one.");
        }
        if (!status.is2xxSuccessful()) {
            throw new NotReadable("GitHub didn't answer (HTTP " + status.value() + "). Try again in a few minutes.");
        }
    }

    private static NotReadable unreachable(RestClientException e) {
        log.warn("GitHub couldn't be reached: {}", e.getMessage());
        return new NotReadable("GitHub couldn't be reached. Try again in a few minutes.");
    }

    private Read download(Repo repo, String version) {
        try {
            return files.get().uri(b -> b.path("/{owner}/{repo}/zip/").path(version.contains("/") ? "refs/heads/" + version : version)
                    .build(repo.owner(), repo.name())).exchange((q, r) -> {
                refuse(r.getStatusCode());
                return unzip(new Limited(r.getBody()));
            });
        } catch (RestClientException e) {
            throw unreachable(e);
        }
    }

    /** Text files a person wrote, the most telling first when it doesn't all fit. Everything left out is said, so nobody assumes it was read. */
    static Read unzip(InputStream in) throws IOException {
        List<CodeFile> found = new ArrayList<>();
        Map<String, Integer> folders = new TreeMap<>();
        List<String> notRead = new ArrayList<>();
        int binaries = 0;
        int entries = 0;
        long unpacked = 0;
        try (ZipInputStream zip = new ZipInputStream(in, StandardCharsets.UTF_8)) {
            for (ZipEntry e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
                if (++entries > MOST_ENTRIES) {
                    throw new NotReadable("The repository has more than " + MOST_ENTRIES + " files, so it can't be read. Ask the candidate to remove what isn't theirs.");
                }
                String path = e.getName().substring(e.getName().indexOf('/') + 1);
                if (e.isDirectory() || path.isBlank()) {
                    continue;
                }
                String folder = notTheirs(path);
                if (folder != null) {
                    folders.merge(folder, 1, Integer::sum);
                    continue;
                }
                String name = path.substring(path.lastIndexOf('/') + 1);
                if (GENERATED.contains(name)) {
                    continue;
                }
                if (SECRETS.matcher(path).matches()) {
                    notRead.add(path + " (may hold passwords, so it was not opened)");
                    continue;
                }
                if (NOT_TEXT.matcher(path).matches()) {
                    binaries++;
                    continue;
                }
                byte[] bytes = zip.readNBytes(MOST_PER_FILE * 4);
                unpacked += bytes.length;
                if (unpacked > MOST_BYTES) {
                    throw new NotReadable("The repository is too large to read. Ask the candidate to remove what isn't theirs.");
                }
                if (isBinary(bytes)) {
                    binaries++;
                    continue;
                }
                String text = new String(bytes, StandardCharsets.UTF_8).replace("\r\n", "\n");
                if (text.length() > MOST_PER_FILE) {
                    notRead.add(path + " (too large)");
                    continue;
                }
                found.add(new CodeFile(path, text));
            }
        }
        folders.forEach((folder, n) -> notRead.add(folder + "/ (" + n + (n == 1 ? " file" : " files") + ", installed or built, not written by the candidate)"));
        if (binaries > 0) {
            notRead.add(binaries + (binaries == 1 ? " picture or other file" : " pictures or other files") + " that aren't text");
        }
        List<CodeFile> kept = new ArrayList<>();
        int room = MOST_TEXT;
        for (CodeFile f : found.stream().sorted(Comparator.comparingInt((CodeFile f) -> weight(f.path())).thenComparing(CodeFile::path)).toList()) {
            if (f.text().length() > room) {
                notRead.add(f.path() + " (the work is larger than one review can hold)");
            } else {
                room -= f.text().length();
                kept.add(f);
            }
        }
        kept.sort(Comparator.comparing(CodeFile::path));
        return new Read(kept, notRead);
    }

    /** The folder of installed packages or build output a path is in; null for the candidate's own files. */
    private static String notTheirs(String path) {
        String[] parts = path.split("/");
        for (int i = 0; i < parts.length - 1; i++) {
            // "bin", "out", "build" and "vendor" are also package names: below src they are the candidate's.
            if (OTHER_PEOPLES.contains(parts[i]) && !Arrays.asList(parts).subList(0, i).contains("src")) {
                return String.join("/", Arrays.asList(parts).subList(0, i + 1));
            }
        }
        return null;
    }

    private static int weight(String path) {
        String p = path.toLowerCase(Locale.ROOT);
        return p.endsWith(".md") ? 0 : p.matches(".*\\.(java|kt|jsx?|tsx?|mjs|py|css|html)") ? 1 : p.matches(".*\\.(xml|ya?ml|properties|toml|sh)") ? 2 : 3;
    }

    private static boolean isBinary(byte[] bytes) {
        for (int i = 0; i < Math.min(bytes.length, 8000); i++) {
            if (bytes[i] == 0) {
                return true;
            }
        }
        return false;
    }

    private List<Commit> history(Repo repo, String commit) {
        JsonNode all = ask("/repos/{owner}/{repo}/commits?per_page=100&sha={sha}", repo, commit);
        if (all == null || !all.isArray()) {
            return null;
        }
        List<Commit> out = new ArrayList<>();
        for (JsonNode c : all) {
            String at = c.at("/commit/committer/date").asText(null);
            String message = c.at("/commit/message").asText("").strip().split("\n")[0];
            out.add(new Commit(at == null ? null : Instant.parse(at), message.length() > 200 ? message.substring(0, 200) : message));
        }
        return out;
    }

    private String checks(Repo repo, String commit) {
        JsonNode all = ask("/repos/{owner}/{repo}/commits/{sha}/check-runs?per_page=50", repo, commit);
        if (all == null || all.path("check_runs").isEmpty()) {
            return null;
        }
        Set<String> said = new LinkedHashSet<>();
        all.path("check_runs").forEach(c -> said.add(c.path("name").asText() + ": " + c.path("conclusion").asText("still running")));
        return said.stream().limit(20).collect(Collectors.joining(", "));
    }

    private JsonNode ask(String path, Repo repo, String commit) {
        try {
            return api.get().uri(path, repo.owner(), repo.name(), commit).retrieve().body(JsonNode.class);
        } catch (RestClientException e) {
            log.info("GitHub's API didn't answer, so this part of a code review is left out: {}", e.getMessage());
            return null;
        }
    }

    /** Stops a download that never ends. */
    private static final class Limited extends FilterInputStream {
        private long left = MOST_BYTES;

        Limited(InputStream in) {
            super(in);
        }

        @Override
        public int read() throws IOException {
            int b = super.read();
            return b < 0 ? b : count(1, b);
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int n = super.read(b, off, len);
            return n < 0 ? n : count(n, n);
        }

        private int count(int n, int value) {
            left -= n;
            if (left < 0) {
                throw new NotReadable("The repository is too large to read. Ask the candidate to remove what isn't theirs.");
            }
            return value;
        }
    }
}
