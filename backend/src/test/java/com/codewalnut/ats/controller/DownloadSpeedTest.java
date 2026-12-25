package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/** PLAT-11: on a slow connection the download is most of the wait: the app's files are kept by the browser, and lists are compressed. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DownloadSpeedTest {

    @LocalServerPort
    private int port;

    private final CookieManager cookies = new CookieManager();
    private final HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build();

    private HttpRequest.Builder to(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).header("Accept-Encoding", "gzip");
    }

    private HttpResponse<byte[]> get(String path) throws Exception {
        return client.send(to(path).build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private static String header(HttpResponse<?> r, String name) {
        return r.headers().firstValue(name).orElse("");
    }

    private static String unzipped(HttpResponse<byte[]> r) throws Exception {
        assertThat(header(r, "Content-Encoding")).isEqualTo("gzip");
        return new String(new GZIPInputStream(new ByteArrayInputStream(r.body())).readAllBytes(), StandardCharsets.UTF_8);
    }

    @BeforeEach
    void signIn() throws Exception {
        get("/api/v1/auth/config");
        String xsrf = cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals("XSRF-TOKEN")).map(HttpCookie::getValue)
                .findFirst().orElseThrow();
        assertThat(client.send(to("/api/v1/auth/dev-login").header("Content-Type", "application/json").header("X-XSRF-TOKEN", xsrf)
                .POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"admin@codewalnut.test\"}")).build(), HttpResponse.BodyHandlers.ofString())
                .statusCode()).isEqualTo(204);
    }

    @Test
    void browsersKeepBuiltFilesButNotAnswers() throws Exception {
        HttpResponse<byte[]> file = get("/assets/download-test-a1b2c3.js");
        assertThat(file.statusCode()).isEqualTo(200);
        assertThat(header(file, "Cache-Control")).contains("max-age=31536000").contains("immutable").doesNotContain("no-store")
                // It can carry the visitor's own XSRF-TOKEN cookie, so no shared cache may keep it.
                .contains("private").doesNotContain("public");
        assertThat(unzipped(file)).contains("line119");

        // A name from another version isn't there: nothing to keep under it.
        HttpResponse<byte[]> gone = get("/assets/index-old.js");
        assertThat(gone.statusCode()).isEqualTo(404);
        assertThat(header(gone, "Cache-Control")).doesNotContain("max-age=31536000");

        // People's details are never kept.
        assertThat(header(get("/api/v1/me"), "Cache-Control")).contains("no-store");
    }

    @Test
    void answersAreCompressed() throws Exception {
        HttpResponse<byte[]> me = get("/api/v1/me");
        String body = unzipped(me);
        assertThat(body).contains("admin@codewalnut.test");
        assertThat(me.body().length).isLessThan(body.length() / 2);
        // Only for a browser that says it can read it.
        HttpResponse<String> plain = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/me")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(header(plain, "Content-Encoding")).isEmpty();
        assertThat(plain.body()).contains("admin@codewalnut.test");
    }
}
