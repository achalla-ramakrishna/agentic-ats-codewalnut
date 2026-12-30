package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codewalnut.ats.domain.PacketMove;
import com.codewalnut.ats.repository.PacketMoveRepository;
import com.codewalnut.ats.security.CompanyContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * ONB-48: a packet moves to Onboarding Grove with a one-time code; the copy here is locked and points there. Fake people
 * only.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PacketMoveFlowTest {

    private static final String NEW_APP = "https://onboarding.codewalnut.test";
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 0, 0, 0, 0};

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PacketMoveRepository moves;

    private final ObjectMapper json = new ObjectMapper();
    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private final String domain = "movers-" + tag + ".test";
    private final RequestPostProcessor admin = user("admin@" + domain);
    private final RequestPostProcessor hr = user("hr@" + domain);
    private final RequestPostProcessor owner = user("owner@" + domain);
    private final String newHireEmail = "kiran." + tag + "@example.test";
    private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    private String packetId;
    private String payroll;
    private String laptop;

    private ResultActions call(MockHttpServletRequestBuilder request, String body) throws Exception {
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request.with(csrf()));
    }

    private String ok(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(request.with(who), body).andExpect(status().is2xxSuccessful()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    private String ok(MockHttpSession session, MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(request.session(session), body).andExpect(status().is2xxSuccessful()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    /** As the other app calls: no sign-in and no CSRF token, only the code. */
    private ResultActions fromOutside(String path, String body) throws Exception {
        return mockMvc.perform(post("/api/v1/public/packet-moves/" + path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private JsonNode collect(String code) throws Exception {
        return json.readTree(fromOutside("collect", "{\"code\":\"" + code + "\"}").andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private ResultActions finish(String code, String appUrl, String fingerprint) throws Exception {
        return fromOutside("finish", "{\"code\":\"%s\",\"appUrl\":\"%s\",\"fingerprint\":\"%s\"}".formatted(code, appUrl, fingerprint));
    }

    private MockHttpSession newHire() throws Exception {
        return (MockHttpSession) mockMvc.perform(post("/api/v1/auth/dev-login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + newHireEmail + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn().getRequest().getSession(false);
    }

    private String member(String name, String role) throws Exception {
        return JsonPath.read(ok(admin, post("/api/v1/users"), """
                {"email":"%s@%s","name":"%s Test","roles":["%s"]}""".formatted(name, domain, name, role)), "$.id");
    }

    private String upload(RequestPostProcessor who, String name) throws Exception {
        return JsonPath.read(mockMvc.perform(multipart("/api/v1/onboarding/files")
                        .file(new MockMultipartFile("file", name, "text/plain", ("Made-up " + name).getBytes(StandardCharsets.UTF_8)))
                        .with(who).with(csrf()))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    /** A packet with something of everything: answers, an uploaded document, notes, files, links and a held session. */
    private void packet() throws Exception {
        ok(user("admin@codewalnut.test"), post("/api/v1/platform/companies"), """
                {"name":"Movers %s","slug":"movers-%s","modules":["ONBOARD"],"domains":["%s"],"adminEmail":"admin@%s"}"""
                .formatted(tag, tag, domain, domain));
        member("hr", "ONBOARDING_COORDINATOR");
        String ownerId = member("owner", "ONBOARDING_TASK_OWNER");
        String mentorId = member("mentor", "ONBOARDING_MENTOR");
        String form = upload(hr, "laptop-policy.txt");
        String template = JsonPath.read(ok(hr, post("/api/v1/onboarding/templates"), """
                {"name":"Engineer","tasks":[
                  {"title":"Your payroll details","category":"PAYROLL","dueOffsetDays":-7,"newHire":true,"asks":[
                    {"label":"Cancelled cheque","type":"DOCUMENT","documentKind":"BANK_PROOF"},
                    {"label":"Bank and branch","type":"TEXT"}]},
                  {"title":"Laptop","category":"IT_EQUIPMENT","dueOffsetDays":-1,"defaultAssigneeId":"%s",
                   "subtasks":["Order it","Hand it over"],"fileIds":["%s"]},
                  {"title":"Induction program","category":"TRAINING","induction":true,"subtasks":["Agentic engineering"]}]}"""
                .formatted(ownerId, form)), "$.id");
        String packet = ok(hr, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Kiran Test","newHireEmail":"%s","jobTitle":"Java Developer",
                 "clientName":"Client %s","joiningDate":"%s"}""".formatted(template, newHireEmail, tag, today.plusDays(10)));
        packetId = JsonPath.read(packet, "$.summary.id");
        payroll = task(packet, "Your payroll details");
        laptop = task(packet, "Laptop");

        MockHttpSession kiran = newHire();
        ok(kiran, put("/api/v1/portal/onboarding/tasks/" + payroll + "/answers"),
                "{\"values\":{\"bank_and_branch\":\"Test Bank, Test Road\"}}");
        ok(kiran, multipart("/api/v1/portal/onboarding/tasks/" + payroll + "/documents")
                .file(new MockMultipartFile("file", "cheque.png", "image/png", PNG)).param("key", "cancelled_cheque"), null);
        ok(owner, patch("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop),
                "{\"status\":\"IN_PROGRESS\",\"note\":\"Ordered on Monday\"}");

        String induction = "/api/v1/onboarding/packets/" + packetId + "/induction";
        ok(hr, put(induction + "/mentor"), "{\"mentorId\":\"" + mentorId + "\"}");
        String session = JsonPath.read(ok(hr, get(induction), null), "$.sessions[0].id");
        ok(hr, patch(induction + "/sessions/" + session), "{\"trainerId\":\"" + ownerId + "\"}");
        ok(hr, post(induction + "/sessions/" + session + "/materials"), "{\"fileIds\":[\"" + upload(hr, "slides.txt") + "\"]}");
        ok(hr, put(induction + "/sessions/" + session + "/held"), "{\"held\":true}");
    }

    private static String task(String packet, String title) {
        return JsonPath.<List<String>>read(packet, "$.tasks[?(@.title == '" + title + "')].id").get(0);
    }

    private String code() throws Exception {
        return JsonPath.read(ok(admin, post("/api/v1/onboarding/packets/" + packetId + "/move"), null), "$.code");
    }

    @Test
    void theWholePacketGoesAlongAndTheCopyHereIsLockedAndPointsThere() throws Exception {
        packet();
        // Only admins; whoever has no code gets nothing.
        call(post("/api/v1/onboarding/packets/" + packetId + "/move").with(hr), null).andExpect(status().isForbidden());
        fromOutside("collect", "{\"code\":\"nonsense\"}").andExpect(status().isNotFound());

        String replaced = code();
        String started = ok(admin, post("/api/v1/onboarding/packets/" + packetId + "/move"), null);
        String code = JsonPath.read(started, "$.code");
        assertThat(code).hasSize(32);
        assertThat((String) JsonPath.read(started, "$.link")).isEqualTo("https://onboarding.example/onboarding#move=" + code);
        fromOutside("collect", "{\"code\":\"" + replaced + "\"}").andExpect(status().isNotFound());

        JsonNode file = collect(code);
        assertThat(file.at("/packet/id").asText()).isEqualTo(packetId);
        assertThat(file.at("/packet/newHireEmail").asText()).isEqualTo(newHireEmail);
        assertThat(file.at("/packet/joiningDate").asText()).isEqualTo(today.plusDays(10).toString());
        assertThat(file.at("/tasks")).hasSize(3);
        assertThat(file.toString()).contains("Ordered on Monday", "Test Bank, Test Road");
        assertThat(file.at("/documents")).hasSize(1);
        assertThat(file.at("/documents/0/fileName").asText()).isEqualTo("cheque.png");
        assertThat(file.at("/documents/0/data").binaryValue()).isEqualTo(PNG);
        assertThat(names(file.at("/files"), "fileName")).containsExactlyInAnyOrder("laptop-policy.txt", "slides.txt");
        assertThat(file.at("/sessions/0/heldAt").asText()).isNotBlank();
        assertThat(names(file.at("/people"), "email"))
                .contains("hr@" + domain, "owner@" + domain, "mentor@" + domain);
        assertThat(names(file.at("/types"), "name")).isNotEmpty();
        sameFieldsAsTheSample(file);

        // Looking changes nothing; collecting twice gives the same.
        assertThat(collect(code)).isEqualTo(file);
        assertThat((String) JsonPath.read(ok(hr, get("/api/v1/onboarding/packets/" + packetId), null), "$.summary.status"))
                .isEqualTo("ACTIVE");

        // Someone still wrote a note: that would be lost, so the move is refused until it is collected again.
        ok(owner, patch("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop), "{\"note\":\"Arrives Friday\"}");
        finish(code, NEW_APP, file.at("/fingerprint").asText()).andExpect(status().isConflict());
        file = collect(code);
        finish(code, "javascript:alert(1)", file.at("/fingerprint").asText()).andExpect(status().isBadRequest());
        finish(code, NEW_APP + "/", file.at("/fingerprint").asText()).andExpect(status().isNoContent());

        // The code worked once.
        fromOutside("collect", "{\"code\":\"" + code + "\"}").andExpect(status().isNotFound());
        finish(code, NEW_APP, file.at("/fingerprint").asText()).andExpect(status().isNotFound());

        // Still readable here, but nobody works on it any more.
        String view = ok(hr, get("/api/v1/onboarding/packets/" + packetId), null);
        assertThat((String) JsonPath.read(view, "$.summary.statusLabel")).isEqualTo("Moved to Onboarding Grove");
        assertThat((String) JsonPath.read(view, "$.moved.link")).isEqualTo(NEW_APP + "/onboarding/packets/" + packetId);
        String refused = call(patch("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop).with(owner),
                "{\"note\":\"Too late\"}").andExpect(status().isConflict()).andReturn().getResponse().getContentAsString();
        assertThat(refused).contains("moved to Onboarding Grove");
        call(post("/api/v1/onboarding/packets/" + packetId + "/move").with(admin), null).andExpect(status().isConflict());

        // The owner and the new hire are pointed to the new app.
        assertThat((List<?>) JsonPath.read(ok(owner, get("/api/v1/onboarding/my-tasks"), null), "$")).isEmpty();
        String moved = ok(owner, get("/api/v1/onboarding/moved-tasks"), null);
        assertThat((Integer) JsonPath.read(moved, "$.count")).isEqualTo(1);
        assertThat((String) JsonPath.read(moved, "$.link")).isEqualTo(NEW_APP + "/onboarding/my-tasks");
        assertThat((Integer) JsonPath.read(ok(hr, get("/api/v1/onboarding/moved-tasks"), null), "$.count")).isZero();
        String portal = ok(newHire(), get("/api/v1/portal/onboarding"), null);
        assertThat((List<?>) JsonPath.read(portal, "$.packets")).isEmpty();
        assertThat((String) JsonPath.read(portal, "$.newAddress")).isEqualTo(NEW_APP + "/welcome");

        // A mistake can be undone here, by an admin.
        call(delete("/api/v1/onboarding/packets/" + packetId + "/move").with(hr), null).andExpect(status().isForbidden());
        ok(admin, delete("/api/v1/onboarding/packets/" + packetId + "/move"), null);
        view = ok(hr, get("/api/v1/onboarding/packets/" + packetId), null);
        assertThat((String) JsonPath.read(view, "$.summary.status")).isEqualTo("ACTIVE");
        assertThat((Object) JsonPath.read(view, "$.moved")).isNull();
        ok(owner, patch("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop), "{\"note\":\"Here again\"}");
        portal = ok(newHire(), get("/api/v1/portal/onboarding"), null);
        assertThat((List<?>) JsonPath.read(portal, "$.packets")).hasSize(1);
        assertThat((Object) JsonPath.read(portal, "$.newAddress")).isNull();
    }

    @Test
    void aCodeStopsWorkingAfterAQuarterOfAnHourAndACancelledPacketStays() throws Exception {
        packet();
        String code = code();
        UUID id = UUID.fromString(packetId);
        CompanyContext.runAs(CompanyContext.ROOT, () -> {
            PacketMove move = moves.findByPacketIdAndUsedAtIsNull(id).get(0);
            assertThat(move.getCodeHash()).doesNotContain(code).hasSize(64);
            assertThat(move.getExpiresAt()).isBetween(Instant.now().plusSeconds(800), Instant.now().plusSeconds(901));
            return null;
        });
        CompanyContext.runAs(company(id), () -> {
            PacketMove move = moves.findByPacketIdAndUsedAtIsNull(id).get(0);
            move.setExpiresAt(Instant.now().minusSeconds(1));
            moves.save(move);
            return null;
        });
        fromOutside("collect", "{\"code\":\"" + code + "\"}").andExpect(status().isNotFound());

        String next = code();
        ok(hr, post("/api/v1/onboarding/packets/" + packetId + "/cancel"), null);
        fromOutside("collect", "{\"code\":\"" + next + "\"}").andExpect(status().isConflict());
        call(post("/api/v1/onboarding/packets/" + packetId + "/move").with(admin), null).andExpect(status().isConflict());
        call(delete("/api/v1/onboarding/packets/" + packetId + "/move").with(admin), null).andExpect(status().isConflict());
    }

    /** The hire is being onboarded, just not here: they aren't offered for a second packet. */
    @Test
    void aMovedHireIsNotReadyToOnboardAgain() throws Exception {
        RequestPostProcessor atsAdmin = user("admin@codewalnut.test");
        String job = JsonPath.read(ok(atsAdmin, post("/api/v1/jobs"),
                "{\"title\":\"Java Developer " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        String hire = JsonPath.read(ok(atsAdmin, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"Kiran " + tag + "\",\"stage\":\"OFFER_SENT\",\"email\":\"" + tag + "@example.test\"}"), "$.id");
        String template = JsonPath.read(ok(atsAdmin, post("/api/v1/onboarding/templates"),
                "{\"name\":\"Move " + tag + "\",\"tasks\":[{\"title\":\"Laptop\",\"category\":\"IT_EQUIPMENT\"}]}"), "$.id");
        String start = "{\"templateId\":\"" + template + "\",\"applicationId\":\"" + hire + "\"}";
        packetId = JsonPath.read(ok(atsAdmin, post("/api/v1/onboarding/packets"), start), "$.summary.id");
        String code = JsonPath.read(ok(atsAdmin, post("/api/v1/onboarding/packets/" + packetId + "/move"), null), "$.code");
        finish(code, NEW_APP, collect(code).at("/fingerprint").asText()).andExpect(status().isNoContent());

        assertThat(JsonPath.<List<String>>read(ok(atsAdmin, get("/api/v1/onboarding/ready"), null), "$[*].applicationId"))
                .doesNotContain(hire);
        call(post("/api/v1/onboarding/packets").with(atsAdmin), start).andExpect(status().isConflict());
    }

    private UUID company(UUID packet) {
        return CompanyContext.runAs(CompanyContext.ROOT, () -> moves.findByPacketIdAndUsedAtIsNull(packet).get(0).getCompanyId());
    }

    private static List<String> names(JsonNode list, String field) {
        List<String> result = new java.util.ArrayList<>();
        list.forEach(n -> result.add(n.path(field).asText()));
        return result;
    }

    /**
     * packet-move-sample.json is the same file as in the Onboarding Grove repo, where it is brought in by a test: a field
     * added to a packet here must be added there too, or it wouldn't move.
     */
    private void sameFieldsAsTheSample(JsonNode file) throws Exception {
        java.nio.file.Files.writeString(java.nio.file.Path.of("target", "packet-move-collected.json"),
                json.writerWithDefaultPrettyPrinter().writeValueAsString(file));
        JsonNode sample = json.readTree(new ClassPathResource("packet-move-sample.json").getInputStream());
        assertThat(fields(file)).isEqualTo(fields(sample));
        for (String part : List.of("packet", "tasks/0", "sessions/0", "documents/0", "files/0", "people/0", "types/0")) {
            assertThat(fields(file.at("/" + part))).as(part).isEqualTo(fields(sample.at("/" + part))).isNotEmpty();
        }
    }

    private static Set<String> fields(JsonNode node) {
        Set<String> names = new TreeSet<>();
        for (Iterator<String> it = node.fieldNames(); it.hasNext();) {
            names.add(it.next());
        }
        return names;
    }
}
