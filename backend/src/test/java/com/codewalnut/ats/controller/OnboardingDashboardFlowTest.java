package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * ONB-15: the onboarding dashboard. Runs in a company made for the test, so the numbers are exact whatever else
 * the shared test database holds. Fake people only.
 */
@SpringBootTest
@AutoConfigureMockMvc
class OnboardingDashboardFlowTest {

    @Autowired
    private MockMvc mockMvc;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private final String domain = "dash-" + tag + ".test";
    private final RequestPostProcessor admin = user("admin@" + domain);
    private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    private ResultActions call(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request.with(who).with(csrf()));
    }

    private String ok(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(who, request, body).andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString();
    }

    private String packet(String template, String name, String client, LocalDate joining) throws Exception {
        return ok(admin, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"%s","jobTitle":"Java Developer","clientName":"%s","joiningDate":"%s"}"""
                .formatted(template, name, client, joining));
    }

    @Test
    void showsHowMuchIsCompleteAndWhatIsStuck() throws Exception {
        ok(user("admin@codewalnut.test"), post("/api/v1/platform/companies"), """
                {"name":"Dashboard %s","slug":"dash-%s","modules":["ONBOARD"],"domains":["%s"],"adminEmail":"admin@%s"}"""
                .formatted(tag, tag, domain, domain));
        String template = JsonPath.read(ok(admin, post("/api/v1/onboarding/templates"), """
                {"name":"Engineer","tasks":[
                  {"title":"Employment form","category":"PAPERWORK","dueOffsetDays":-7},
                  {"title":"Payroll","category":"PAYROLL","dueOffsetDays":-5},
                  {"title":"Laptop","category":"IT_EQUIPMENT","dueOffsetDays":-1},
                  {"title":"Sabre induction","category":"CLIENT","dueOffsetDays":0}]}"""), "$.id");
        // Asha joins in 3 days: the form is done, payroll is overdue. Ravi joins in a month.
        String asha = packet(template, "Asha Test", "Sabre", today.plusDays(3));
        packet(template, "Ravi Test", "Maersk", today.plusDays(30));
        String ashaId = JsonPath.read(asha, "$.summary.id");
        String form = JsonPath.<List<String>>read(asha, "$.tasks[?(@.title == 'Employment form')].id").get(0);
        ok(admin, patch("/api/v1/onboarding/packets/" + ashaId + "/tasks/" + form), "{\"status\":\"DONE\"}");

        String d = ok(admin, get("/api/v1/onboarding/dashboard"), null);
        assertThat((Integer) JsonPath.read(d, "$.overall.activePackets")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(d, "$.overall.tasks")).isEqualTo(8);
        assertThat((Integer) JsonPath.read(d, "$.overall.finishedTasks")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(d, "$.overall.percentComplete")).isEqualTo(12);
        assertThat((Integer) JsonPath.read(d, "$.overall.overdueTasks")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(d, "$.overall.unassignedTasks")).isEqualTo(7);

        assertThat(JsonPath.<List<String>>read(d, "$.joiningSoon[*].newHireName")).containsExactly("Asha Test");
        assertThat((Integer) JsonPath.read(d, "$.joiningSoon[0].percentComplete")).isEqualTo(25);
        assertThat(JsonPath.<List<String>>read(d, "$.atRisk[*].newHireName")).containsExactly("Asha Test");
        assertThat((String) JsonPath.read(d, "$.atRisk[0].reason"))
                .contains("1 task is overdue").contains("joins in 3 days at 25%");

        assertThat(JsonPath.<List<String>>read(d, "$.byClient[*].clientName")).containsExactly("Maersk", "Sabre");
        assertThat((String) JsonPath.read(d, "$.byCategory[0].category")).isEqualTo("PAYROLL");
        assertThat((Integer) JsonPath.read(d, "$.timeToOnboard.completedPackets")).isZero();
    }

    @Test
    void onlyThoseWhoRunOnboardingSeeIt() throws Exception {
        call(user("recruiter@codewalnut.test"), get("/api/v1/onboarding/dashboard"), null).andExpect(status().isForbidden());
        call(user("finance@codewalnut.test"), get("/api/v1/onboarding/dashboard"), null).andExpect(status().isForbidden());
        ok(user("hr@codewalnut.test"), get("/api/v1/onboarding/dashboard"), null);
    }
}
