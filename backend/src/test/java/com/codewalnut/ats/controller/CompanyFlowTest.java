package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * ADR-0034 / ADR-0035: one platform, many companies. Platform admins create companies and choose their modules;
 * each company's data, members and roles stay its own; one person can work in several companies. Fake data only.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CompanyFlowTest {

    private static final RequestPostProcessor PLATFORM_ADMIN = user("admin@codewalnut.test");
    private static final RequestPostProcessor CW_HR = user("hr@codewalnut.test");
    private static final RequestPostProcessor CW_RECRUITER = user("recruiter@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;

    /** The test database outlives the run, so every company and person here is new each time. */
    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private final String slug = "acme-" + tag;
    private final String domain = "acme-" + tag + ".test";
    private final RequestPostProcessor acmeAdmin = user("admin@" + domain);

    private ResultActions call(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request.with(who).with(csrf()));
    }

    private String ok(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(who, request, body).andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString();
    }

    private String createAcme() throws Exception {
        String body = """
                {"name":"Acme %s","slug":"%s","modules":["ONBOARD"],"domains":["%s"],
                 "adminEmail":"admin@%s","adminName":"Acme Admin"}""".formatted(tag, slug, domain, domain);
        String created = call(PLATFORM_ADMIN, post("/api/v1/platform/companies"), body)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(created, "$.activeMembers")).isEqualTo(1);
        return JsonPath.read(created, "$.id");
    }

    private String template(RequestPostProcessor who, String name) throws Exception {
        return JsonPath.read(ok(who, post("/api/v1/onboarding/templates"),
                "{\"name\":\"" + name + "\",\"tasks\":[{\"title\":\"Laptop\",\"category\":\"IT_EQUIPMENT\"}]}"), "$.id");
    }

    @Test
    void onlyPlatformAdminsRunThePlatform() throws Exception {
        call(CW_HR, get("/api/v1/platform/companies"), null).andExpect(status().isForbidden());
        call(CW_RECRUITER, post("/api/v1/platform/companies"),
                "{\"name\":\"X\",\"slug\":\"x-" + tag + "\",\"modules\":[],\"adminEmail\":\"a@x.test\"}")
                .andExpect(status().isForbidden());
        List<String> slugs = JsonPath.read(ok(PLATFORM_ADMIN, get("/api/v1/platform/companies"), null), "$[*].slug");
        assertThat(slugs).contains("codewalnut");
        List<String> nav = JsonPath.read(ok(PLATFORM_ADMIN, get("/api/v1/me"), null), "$.navigation[*].key");
        assertThat(nav).contains("platform-companies");
        assertThat(JsonPath.<List<String>>read(ok(CW_HR, get("/api/v1/me"), null), "$.navigation[*].key"))
                .doesNotContain("platform-companies");
    }

    @Test
    void aCompanySeesOnlyItsOwnDataAndModules() throws Exception {
        createAcme();
        // The new company's admin works in it, with only the module it bought.
        String me = ok(acmeAdmin, get("/api/v1/me"), null);
        assertThat((String) JsonPath.read(me, "$.company.slug")).isEqualTo(slug);
        assertThat(JsonPath.<List<String>>read(me, "$.navigation[*].key"))
                .contains("onboarding", "onboarding-templates", "users")
                .doesNotContain("jobs", "candidates", "dashboard", "platform-companies");
        call(acmeAdmin, get("/api/v1/jobs"), null).andExpect(status().isForbidden());

        // Each company's templates are its own, in lists and by id.
        String acmeTemplate = template(acmeAdmin, "Acme engineer " + tag);
        String cwTemplate = template(CW_HR, "CodeWalnut engineer " + tag);
        List<String> acmeIds = JsonPath.read(ok(acmeAdmin, get("/api/v1/onboarding/templates"), null), "$[*].id");
        List<String> cwIds = JsonPath.read(ok(CW_HR, get("/api/v1/onboarding/templates"), null), "$[*].id");
        assertThat(acmeIds).containsExactly(acmeTemplate);
        assertThat(cwIds).contains(cwTemplate).doesNotContain(acmeTemplate);
        call(acmeAdmin, get("/api/v1/onboarding/templates/" + cwTemplate), null).andExpect(status().isNotFound());
        call(CW_HR, get("/api/v1/onboarding/templates/" + acmeTemplate), null).andExpect(status().isNotFound());

        // Members and the audit log are per company too.
        List<String> acmeUsers = JsonPath.read(ok(acmeAdmin, get("/api/v1/users"), null), "$[*].email");
        assertThat(acmeUsers).containsExactly("admin@" + domain);
        List<String> acmeAudit = JsonPath.read(ok(acmeAdmin, get("/api/v1/audit-log?size=100"), null), "$..action");
        assertThat(acmeAudit).contains("COMPANY_CREATED", "ONBOARDING_TEMPLATE_CREATED");
        String cwAudit = ok(PLATFORM_ADMIN, get("/api/v1/audit-log?size=200"), null);
        assertThat(cwAudit).doesNotContain(acmeTemplate);
    }

    @Test
    void switchingOffAModuleTakesItAwayAndSuspendingLocksTheCompany() throws Exception {
        String acme = createAcme();
        ok(acmeAdmin, get("/api/v1/onboarding/templates"), null);
        ok(PLATFORM_ADMIN, put("/api/v1/platform/companies/" + acme), "{\"modules\":[]}");
        call(acmeAdmin, get("/api/v1/onboarding/templates"), null).andExpect(status().isForbidden());
        assertThat(JsonPath.<List<String>>read(ok(acmeAdmin, get("/api/v1/me"), null), "$.navigation[*].key"))
                .doesNotContain("onboarding", "my-onboarding-tasks");

        ok(PLATFORM_ADMIN, put("/api/v1/platform/companies/" + acme), "{\"status\":\"SUSPENDED\"}");
        call(acmeAdmin, get("/api/v1/me"), null).andExpect(status().isUnauthorized());
        // The home company can't be suspended.
        String cw = JsonPath.<List<String>>read(ok(PLATFORM_ADMIN, get("/api/v1/platform/companies"), null),
                "$[?(@.slug == 'codewalnut')].id").get(0);
        call(PLATFORM_ADMIN, put("/api/v1/platform/companies/" + cw), "{\"status\":\"SUSPENDED\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void onePersonWorksInTwoCompaniesAndSwitches() throws Exception {
        String acme = createAcme();
        String email = "multi-" + tag + "@codewalnut.test";
        // CodeWalnut's admin adds them as an onboarding coordinator; Acme's admin adds the same person.
        ok(PLATFORM_ADMIN, post("/api/v1/users"), "{\"email\":\"" + email + "\",\"roles\":[\"ONBOARDING_COORDINATOR\"]}");
        ok(acmeAdmin, post("/api/v1/users"), "{\"email\":\"" + email + "\",\"roles\":[\"ONBOARDING_COORDINATOR\"]}");
        call(acmeAdmin, post("/api/v1/users"), "{\"email\":\"" + email + "\",\"roles\":[\"ONBOARDING_COORDINATOR\"]}")
                .andExpect(status().isConflict());
        // Someone outside Acme's domains can only be an AI interview reviewer there.
        call(acmeAdmin, post("/api/v1/users"), "{\"email\":\"someone-" + tag + "@gmail.com\",\"roles\":[\"ADMIN\"]}")
                .andExpect(status().isBadRequest());

        RequestPostProcessor person = user(email);
        MockHttpSession session = new MockHttpSession();
        String me = mockMvc.perform(get("/api/v1/me").with(person).session(session)).andReturn().getResponse().getContentAsString();
        List<String> companies = JsonPath.read(me, "$.companies[*].id");
        assertThat(companies).hasSize(2).contains(acme);
        String acmeTemplate = template(acmeAdmin, "Acme only " + tag);

        mockMvc.perform(post("/api/v1/me/company").with(person).with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"companyId\":\"" + acme + "\"}"))
                .andExpect(status().isOk());
        String afterSwitch = mockMvc.perform(get("/api/v1/onboarding/templates").with(person).session(session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(afterSwitch, "$[*].id")).containsExactly(acmeTemplate);
        String meNow = mockMvc.perform(get("/api/v1/me").with(person).session(session)).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(meNow, "$.company.id")).isEqualTo(acme);

        // A company they don't belong to can't be chosen.
        mockMvc.perform(post("/api/v1/me/company").with(user("hr@codewalnut.test")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"companyId\":\"" + acme + "\"}"))
                .andExpect(status().isNotFound());
    }
}
