package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.Role;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.repository.AuditLogRepository;
import com.codewalnut.ats.repository.CompanyMemberRepository;
import com.codewalnut.ats.security.CompanyContext;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
class UserControllerTest {

    private static final RequestPostProcessor ADMIN = user("admin@codewalnut.test");
    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private AppUserRepository userRepository;

    @Autowired
    private CompanyMemberRepository memberRepository;

    @Autowired
    private org.springframework.transaction.support.TransactionTemplate transactions;

    private static String uniqueEmail() {
        return "user-" + UUID.randomUUID().toString().substring(0, 8) + "@codewalnut.com";
    }

    private String createUser(String email, String rolesJson) throws Exception {
        String body = mockMvc.perform(post("/api/v1/users").with(ADMIN).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"name\":\"Test\",\"roles\":" + rolesJson + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    @Test
    void adminCanListUsers() throws Exception {
        mockMvc.perform(get("/api/v1/users").with(ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(7)));
    }

    @Test
    void nonAdminIsDeniedAndTheDenialIsAudited() throws Exception {
        mockMvc.perform(get("/api/v1/users").with(RECRUITER)).andExpect(status().isForbidden());

        assertThat(auditLogRepository.findByActionAndActorEmailOrderByCreatedAtDesc(
                AuditAction.ACCESS_DENIED, "recruiter@codewalnut.test")).isNotEmpty();
    }

    @Test
    void nonAdminCannotCreateUsers() throws Exception {
        mockMvc.perform(post("/api/v1/users").with(RECRUITER).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + uniqueEmail() + "\",\"roles\":[\"ADMIN\"]}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCreatesAUserWithLowerCasedEmailAndItIsAudited() throws Exception {
        String email = uniqueEmail();
        mockMvc.perform(post("/api/v1/users").with(ADMIN).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email.toUpperCase() + "\",\"roles\":[\"RECRUITER\",\"INTERVIEWER\"]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.roles.length()").value(2))
                .andExpect(jsonPath("$.active").value(true));

        assertThat(auditLogRepository.findByActionAndActorEmailOrderByCreatedAtDesc(
                        AuditAction.USER_CREATED, "admin@codewalnut.test"))
                .anyMatch(entry -> entry.getDetails().contains(email));
    }

    /** INT-58 */
    @Test
    void losingSightOfCandidatesAlsoEndsTheCopiesOfInterviewEmails() throws Exception {
        String id = createUser(uniqueEmail(), "[\"RECRUITER\"]");
        mockMvc.perform(patch("/api/v1/users/" + id).with(ADMIN).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"interviewCopies\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.interviewCopies").value(true));
        mockMvc.perform(patch("/api/v1/users/" + id).with(ADMIN).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Still copied\"}"))
                .andExpect(jsonPath("$.interviewCopies").value(true));
        mockMvc.perform(patch("/api/v1/users/" + id).with(ADMIN).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"roles\":[\"INTERVIEWER\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.interviewCopies").value(false));
    }

    @Test
    void duplicateEmailIsAConflict() throws Exception {
        String email = uniqueEmail();
        createUser(email, "[\"RECRUITER\"]");
        mockMvc.perform(post("/api/v1/users").with(ADMIN).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"roles\":[\"RECRUITER\"]}"))
                .andExpect(status().isConflict());
    }

    @Test
    void emailOutsideAllowedDomainsIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/users").with(ADMIN).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"someone@gmail.com\",\"roles\":[\"RECRUITER\"]}"))
                .andExpect(status().isBadRequest());
    }

    /** AUTH-25 (ADR-0059): onboarding roles are given in Onboarding Grove; one from before opens nothing here and can be taken away. */
    @Test
    void onboardingRolesAreNotGivenHereAnyMore() throws Exception {
        for (Role role : Role.RETIRED) {
            mockMvc.perform(post("/api/v1/users").with(ADMIN).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + uniqueEmail() + "\",\"roles\":[\"" + role + "\"]}"))
                    .andExpect(status().isBadRequest());
        }
        String email = uniqueEmail();
        String id = createUser(email, "[\"INTERVIEWER\"]");
        mockMvc.perform(patch("/api/v1/users/" + id).with(ADMIN).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[\"INTERVIEWER\",\"ONBOARDING_MENTOR\"]}"))
                .andExpect(status().isBadRequest());

        // Someone who has had one since before the apps were separated.
        CompanyContext.runAs(CompanyContext.home(), () -> transactions.execute(tx -> {
            var member = memberRepository.findByUserId(UUID.fromString(id)).orElseThrow();
            member.getRoles().clear();
            member.getRoles().add(Role.ONBOARDING_COORDINATOR);
            return memberRepository.save(member);
        }));
        RequestPostProcessor person = user(email);
        mockMvc.perform(get("/api/v1/me").with(person)).andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("ONBOARDING_COORDINATOR"))
                .andExpect(jsonPath("$.capabilities.length()").value(0))
                .andExpect(jsonPath("$.navigation.length()").value(0));
        mockMvc.perform(get("/api/v1/jobs").with(person)).andExpect(status().isForbidden());

        // They can be given a hiring role next to it, and have it taken away.
        for (String roles : java.util.List.of("[\"ONBOARDING_COORDINATOR\",\"RECRUITER\"]", "[\"RECRUITER\"]")) {
            mockMvc.perform(patch("/api/v1/users/" + id).with(ADMIN).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"roles\":" + roles + "}"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/v1/jobs").with(person)).andExpect(status().isOk());
    }

    /** ADR-0059: the onboarding addresses are gone from this app, even for an admin. */
    @Test
    void onboardingIsNotServedHere() throws Exception {
        for (String path : java.util.List.of("packets", "templates", "my-tasks", "approvals")) {
            mockMvc.perform(get("/api/v1/onboarding/" + path).with(ADMIN)).andExpect(status().isNotFound());
        }
    }

    @Test
    void anOutsideAddressCanBeAnAiInterviewReviewerOnlyAndSignsInAsStaff() throws Exception {
        String email = "reviewer-" + UUID.randomUUID().toString().substring(0, 8) + "@gmail.com";
        // AINT-22: any other role, or a mix, is refused for a non-CodeWalnut address.
        mockMvc.perform(post("/api/v1/users").with(ADMIN).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"roles\":[\"AI_INTERVIEW_REVIEWER\",\"RECRUITER\"]}"))
                .andExpect(status().isBadRequest());
        String id = createUser(email.toUpperCase(), "[\"AI_INTERVIEW_REVIEWER\"]");
        mockMvc.perform(patch("/api/v1/users/" + id).with(ADMIN).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[\"ADMIN\"]}"))
                .andExpect(status().isBadRequest());
        // Signs in as staff (not as a candidate) and sees only AI interview reviews.
        var session = (org.springframework.mock.web.MockHttpSession) mockMvc.perform(post("/api/v1/auth/dev-login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\"}"))
                .andReturn().getRequest().getSession(false);
        mockMvc.perform(get("/api/v1/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.navigation[*].key").value(org.hamcrest.Matchers.contains("my-reviews")));
        mockMvc.perform(get("/api/v1/ai-reviews").session(session)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/jobs").session(session)).andExpect(status().isForbidden());
        // Other Gmail users are still candidates.
        var candidate = (org.springframework.mock.web.MockHttpSession) mockMvc.perform(post("/api/v1/auth/dev-login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"someone-else-" + UUID.randomUUID() + "@gmail.com\"}"))
                .andReturn().getRequest().getSession(false);
        mockMvc.perform(get("/api/v1/ai-reviews").session(candidate)).andExpect(status().isForbidden());
    }

    @Test
    void userNeedsAtLeastOneRole() throws Exception {
        mockMvc.perform(post("/api/v1/users").with(ADMIN).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + uniqueEmail() + "\",\"roles\":[]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownRoleIsABadRequest() throws Exception {
        mockMvc.perform(post("/api/v1/users").with(ADMIN).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + uniqueEmail() + "\",\"roles\":[\"SUPERUSER\"]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void roleChangeTakesEffectOnTheNextRequest() throws Exception {
        String email = uniqueEmail();
        String id = createUser(email, "[\"INTERVIEWER\"]");

        mockMvc.perform(get("/api/v1/me").with(user(email)))
                .andExpect(jsonPath("$.navigation.length()").value(5));

        mockMvc.perform(patch("/api/v1/users/" + id).with(ADMIN).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[\"RECRUITER\"]}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/me").with(user(email)))
                .andExpect(jsonPath("$.roles[0]").value("RECRUITER"))
                .andExpect(jsonPath("$.navigation[2].key").value("candidates"));

        assertThat(auditLogRepository.findByActionAndActorEmailOrderByCreatedAtDesc(
                        AuditAction.USER_UPDATED, "admin@codewalnut.test"))
                .anyMatch(entry -> id.equals(entry.getEntityId()));
    }

    @Test
    void deactivatedUserLosesAccessImmediately() throws Exception {
        String email = uniqueEmail();
        String id = createUser(email, "[\"RECRUITER\"]");
        mockMvc.perform(get("/api/v1/me").with(user(email))).andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/users/" + id).with(ADMIN).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(get("/api/v1/me").with(user(email))).andExpect(status().isUnauthorized());
    }

    @Test
    void adminCannotLockThemselvesOut() throws Exception {
        String adminId = userRepository.findByEmail("admin@codewalnut.test").orElseThrow().getId().toString();

        mockMvc.perform(patch("/api/v1/users/" + adminId).with(ADMIN).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[\"RECRUITER\"]}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/api/v1/users/" + adminId).with(ADMIN).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updatingAnUnknownUserIs404() throws Exception {
        mockMvc.perform(patch("/api/v1/users/" + UUID.randomUUID()).with(ADMIN).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void signedInButUnprovisionedUserIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/me").with(user("ghost@codewalnut.com")))
                .andExpect(status().isUnauthorized());
    }
}
