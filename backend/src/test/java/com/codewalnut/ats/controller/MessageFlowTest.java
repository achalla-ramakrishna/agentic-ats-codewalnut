package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codewalnut.ats.client.FakeMailClient;
import com.codewalnut.ats.client.MailClient.Email;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Candidate chat, team chat and email from the ATS (MSG-09…MSG-18). Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class MessageFlowTest {

    private static final RequestPostProcessor ADMIN = user("admin@codewalnut.test");
    private static final RequestPostProcessor HIRING_MANAGER = user("hiring.manager@codewalnut.test");
    private static final RequestPostProcessor INTERVIEWER = user("interviewer@codewalnut.test");
    private static final RequestPostProcessor APPROVER = user("approver@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FakeMailClient mail;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);

    @AfterEach
    void resetMail() {
        mail.setConnected(true);
        mail.setFailing(false);
    }

    private ResultActions send(RequestPostProcessor who, String url, String body) throws Exception {
        return mockMvc.perform(post(url).with(who).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** The opening of the last {@link #application} call. */
    private String job;

    /** A new candidate in a new opening; returns the application id. */
    private String application(String email) throws Exception {
        job = JsonPath.read(send(ADMIN, "/api/v1/jobs", "{\"title\":\"Intern " + tag + "\",\"hiringType\":\"INTERNAL\"}")
                .andReturn().getResponse().getContentAsString(), "$.id");
        String body = "{\"name\":\"Meera Iyer\",\"stage\":\"SCREENING\"" + (email != null ? ",\"email\":\"" + email + "\"" : "") + "}";
        return JsonPath.read(send(ADMIN, "/api/v1/jobs/" + job + "/applications", body)
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private MockHttpSession candidate(String email) throws Exception {
        return (MockHttpSession) mockMvc.perform(post("/api/v1/auth/dev-login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\"}"))
                .andReturn().getRequest().getSession(false);
    }

    private static String candidateMessage(String text, boolean email, String subject) {
        return "{\"channel\":\"CANDIDATE\",\"body\":\"" + text + "\",\"sendEmail\":" + email
                + (subject != null ? ",\"subject\":\"" + subject + "\"" : "") + "}";
    }

    @Test
    void staffEmailTheCandidateFromTheirGmailAndItLandsInTheConversation() throws Exception {
        String email = "meera." + tag + "@gmail.com";
        String app = application(email);

        send(ADMIN, "/api/v1/applications/" + app + "/messages",
                candidateMessage("Hi Meera,\\n\\nYou have been shortlisted.", true, "You're shortlisted\\r\\nBcc: evil@example.com"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.emailed").value(true))
                .andExpect(jsonPath("$.subject").value("You're shortlisted\r\nBcc: evil@example.com"));

        Email sent = mail.sent().get(mail.sent().size() - 1);
        assertThat(sent.to()).isEqualTo(email);
        assertThat(sent.body()).startsWith("Hi Meera,\n\nYou have been shortlisted.")
                // MSG-27: the link opens this very chat.
                .contains("Answer in the chat: http://localhost/?chat=" + app + "\n").contains(email);

        mockMvc.perform(get("/api/v1/applications/" + app + "/history").with(ADMIN))
                .andExpect(jsonPath("$[0].type").value("EMAIL_SENT"));
        mockMvc.perform(get("/api/v1/applications/" + app + "/messages").param("channel", "CANDIDATE").with(ADMIN))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].authorType").value("STAFF"));
        // The opening's list shows they were emailed, so a bulk email can skip them.
        mockMvc.perform(get("/api/v1/jobs/" + job + "/applications").with(ADMIN))
                .andExpect(jsonPath("$[0].lastEmailedAt").isNotEmpty());

        // PIPE-23: an email written from a template is remembered as that template in the Workflow view.
        send(ADMIN, "/api/v1/applications/" + app + "/messages",
                "{\"channel\":\"CANDIDATE\",\"body\":\"Hi Meera, please share your résumé.\",\"subject\":\"Résumé\","
                        + "\"sendEmail\":true,\"templateKey\":\"resume_request\"}")
                .andExpect(status().isCreated());
        mockMvc.perform(get("/api/v1/workflow").param("jobId", job).with(ADMIN))
                .andExpect(jsonPath("$.rows[0].emails.length()").value(2))
                .andExpect(jsonPath("$.rows[0].emails[0].templateKey").value("resume_request"))
                .andExpect(jsonPath("$.rows[0].emails[1].templateKey").doesNotExist());
        send(ADMIN, "/api/v1/applications/" + app + "/messages",
                "{\"channel\":\"CANDIDATE\",\"body\":\"x\",\"sendEmail\":false,\"templateKey\":\"Bad Key!\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void candidateSeesTheConversationRepliesAndStaffSeeItAwaitingReply() throws Exception {
        String email = "chat." + tag + "@gmail.com";
        String app = application(email);
        send(ADMIN, "/api/v1/applications/" + app + "/messages", candidateMessage("Can you share your notice period?", false, null))
                .andExpect(jsonPath("$.emailed").value(false));
        send(ADMIN, "/api/v1/applications/" + app + "/messages",
                "{\"channel\":\"TEAM\",\"body\":\"Internal: strong React skills\",\"sendEmail\":true}")
                .andExpect(jsonPath("$.emailed").value(false));
        MockHttpSession session = candidate(email);

        mockMvc.perform(get("/api/v1/candidate/applications").session(session))
                .andExpect(jsonPath("$[0].id").value(app))
                .andExpect(jsonPath("$[0].newMessages").value(1));
        String thread = mockMvc.perform(get("/api/v1/candidate/applications/" + app + "/messages").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].fromMe").value(false))
                .andExpect(jsonPath("$[0].authorName").value("Dev Admin, CodeWalnut"))
                .andReturn().getResponse().getContentAsString();
        assertThat(thread).doesNotContain("Internal", "admin@codewalnut.test");
        mockMvc.perform(get("/api/v1/candidate/applications").session(session))
                .andExpect(jsonPath("$[0].newMessages").value(0));

        mockMvc.perform(post("/api/v1/candidate/applications/" + app + "/messages").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"30 days, can join 1 Nov\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fromMe").value(true));

        String inbox = mockMvc.perform(get("/api/v1/messages/inbox").with(HIRING_MANAGER))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        java.util.List<java.util.Map<String, Object>> mine = JsonPath.read(inbox, "$[?(@.applicationId == '" + app + "')]");
        assertThat(mine).hasSize(1);
        assertThat(mine.get(0)).containsEntry("awaitingReply", true).containsEntry("preview", "30 days, can join 1 Nov");
        mockMvc.perform(get("/api/v1/applications/" + app + "/messages").param("channel", "TEAM").with(HIRING_MANAGER))
                .andExpect(jsonPath("$[0].body").value("Internal: strong React skills"));
    }

    @Test
    void candidatesCannotReachOtherPeoplesConversations() throws Exception {
        String app = application("owner." + tag + "@gmail.com");
        MockHttpSession stranger = candidate("stranger." + tag + "@gmail.com");

        mockMvc.perform(get("/api/v1/candidate/applications/" + app + "/messages").session(stranger))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/candidate/applications/" + app + "/messages").session(stranger).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"hi\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/applications/" + app + "/messages").param("channel", "TEAM").session(stranger))
                .andExpect(status().isForbidden());
    }

    @Test
    void onlyPeopleWhoWorkWithCandidatesCanMessage() throws Exception {
        String app = application("perm." + tag + "@gmail.com");
        send(HIRING_MANAGER, "/api/v1/applications/" + app + "/messages", candidateMessage("Hello from the HM", false, null))
                .andExpect(status().isCreated());
        send(INTERVIEWER, "/api/v1/applications/" + app + "/messages", candidateMessage("hi", false, null))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/messages/inbox").with(APPROVER)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/messages/inbox")).andExpect(status().isUnauthorized());
    }

    @Test
    void emailNeedsAnAddressAConnectionAndAWorkingGmail() throws Exception {
        String noEmail = application(null);
        send(ADMIN, "/api/v1/applications/" + noEmail + "/messages", candidateMessage("Hi", true, null))
                .andExpect(status().isBadRequest());

        String app = application("gmail." + tag + "@gmail.com");
        mail.setConnected(false);
        send(ADMIN, "/api/v1/applications/" + app + "/messages", candidateMessage("Hi", true, null))
                .andExpect(status().isPreconditionRequired());
        mail.setConnected(true);
        mail.setFailing(true);
        send(ADMIN, "/api/v1/applications/" + app + "/messages", candidateMessage("Hi", true, null))
                .andExpect(status().isBadGateway());

        mockMvc.perform(get("/api/v1/applications/" + app + "/messages").param("channel", "CANDIDATE").with(ADMIN))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void candidatesAreRateLimited() throws Exception {
        String email = "flood." + tag + "@gmail.com";
        String app = application(email);
        MockHttpSession session = candidate(email);
        for (int i = 0; i < 20; i++) {
            mockMvc.perform(post("/api/v1/candidate/applications/" + app + "/messages").session(session).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"msg " + i + "\"}"))
                    .andExpect(status().isCreated());
        }
        mockMvc.perform(post("/api/v1/candidate/applications/" + app + "/messages").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"one more\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void blankOrOversizedMessagesAreRefused() throws Exception {
        String app = application("size." + tag + "@gmail.com");
        send(ADMIN, "/api/v1/applications/" + app + "/messages", "{\"channel\":\"TEAM\",\"body\":\"   \"}")
                .andExpect(status().isBadRequest());
        send(ADMIN, "/api/v1/applications/" + app + "/messages",
                "{\"channel\":\"TEAM\",\"body\":\"" + "x".repeat(10_001) + "\"}")
                .andExpect(status().isBadRequest());
    }

    private String thread(RequestPostProcessor who, String app, String channel) throws Exception {
        return mockMvc.perform(get("/api/v1/applications/" + app + "/messages").param("channel", channel).with(who))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private void answers(MockHttpSession candidate, String app, String text) throws Exception {
        mockMvc.perform(post("/api/v1/candidate/applications/" + app + "/messages").session(candidate).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"" + text + "\"}")).andExpect(status().isCreated());
    }

    private static String team(String text, String... colleagues) {
        return "{\"channel\":\"TEAM\",\"body\":\"" + text + "\",\"colleagues\":["
                + java.util.Arrays.stream(colleagues).map(e -> "\"" + e + "\"").collect(java.util.stream.Collectors.joining(",")) + "]}";
    }

    private Email last() {
        return mail.sent().get(mail.sent().size() - 1);
    }

    /** MSG-28 */
    @Test
    void whatACandidateWritesIsEmailedToWhoWroteToThemWithALinkToTheChat() throws Exception {
        String email = "answers." + tag + "@gmail.com";
        String app = application(email);
        MockHttpSession candidate = candidate(email);

        // Nobody wrote yet: whoever made the opening hears about it.
        answers(candidate, app, "Is the role remote?");
        assertThat(last().to()).isEqualTo("admin@codewalnut.test");
        assertThat(last().body()).startsWith("Meera Iyer wrote in the chat about Intern " + tag + ":\n\nIs the role remote?")
                .contains("http://localhost/candidates/" + app + "?tab=candidate");

        // A second message right after it is no second email.
        int before = mail.sent().size();
        answers(candidate, app, "I live in Pune");
        assertThat(mail.sent()).hasSize(before);

        send(HIRING_MANAGER, "/api/v1/applications/" + app + "/messages", candidateMessage("Yes, it is", false, null))
                .andExpect(status().isCreated());
        answers(candidate, app, "Great, thanks");
        assertThat(mail.sent()).hasSize(before + 1);
        assertThat(last().to()).isEqualTo("hiring.manager@codewalnut.test");

        // Their message is saved whatever happens to the email.
        send(HIRING_MANAGER, "/api/v1/applications/" + app + "/messages", candidateMessage("Anything else?", false, null));
        mail.setFailing(true);
        answers(candidate, app, "No, that is all");
        assertThat(thread(ADMIN, app, "CANDIDATE")).contains("No, that is all");
    }

    /** MSG-29 */
    @Test
    void aColleagueGetsATeamMessageByEmailAndAnswersInTheSameChat() throws Exception {
        String app = application("colleague." + tag + "@gmail.com");
        // Not in this chat: neither reading nor writing, nor who the candidate is.
        send(INTERVIEWER, "/api/v1/applications/" + app + "/messages", team("hi")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/applications/" + app + "/messages").param("channel", "TEAM").with(INTERVIEWER)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/applications/" + app + "/team-chat").with(INTERVIEWER)).andExpect(status().isForbidden());

        send(ADMIN, "/api/v1/applications/" + app + "/messages", team("Between us: the budget is tight")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.emailed").value(false)).andExpect(jsonPath("$.sentTo.length()").value(0));
        send(ADMIN, "/api/v1/applications/" + app + "/messages", team("Can you interview her on Monday?", "Interviewer@codewalnut.test"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.emailed").value(true))
                .andExpect(jsonPath("$.sentTo[0]").value("interviewer@codewalnut.test"));
        assertThat(last().to()).isEqualTo("interviewer@codewalnut.test");
        assertThat(last().subject()).contains("wrote to you about Meera Iyer");
        assertThat(last().body()).contains("Can you interview her on Monday?").contains("http://localhost/chat/" + app + "\n");

        // They read what was sent to them, not the rest, and answer.
        assertThat(thread(INTERVIEWER, app, "TEAM")).contains("on Monday?").doesNotContain("budget");
        String chat = mockMvc.perform(get("/api/v1/applications/" + app + "/team-chat").with(INTERVIEWER)).andExpect(status().isOk())
                .andExpect(jsonPath("$.candidateName").value("Meera Iyer")).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<java.util.List<String>>read(chat, "$.people[?(@.inChat == true)].email")).containsExactly("admin@codewalnut.test");
        assertThat(JsonPath.<java.util.List<String>>read(chat, "$.people[*].email")).doesNotContain("approver@codewalnut.test");
        send(INTERVIEWER, "/api/v1/applications/" + app + "/messages", team("Yes, at 3 pm", "admin@codewalnut.test")).andExpect(status().isCreated());
        assertThat(last().to()).isEqualTo("admin@codewalnut.test");
        // The hiring team has the chat on the candidate's page.
        assertThat(last().body()).contains("http://localhost/candidates/" + app + "?tab=team");
        assertThat(thread(HIRING_MANAGER, app, "TEAM")).contains("budget", "at 3 pm");

        // Only this chat: not the candidate's, and not to just anyone.
        mockMvc.perform(get("/api/v1/applications/" + app + "/messages").param("channel", "CANDIDATE").with(INTERVIEWER)).andExpect(status().isForbidden());
        send(INTERVIEWER, "/api/v1/applications/" + app + "/messages", candidateMessage("hi", false, null)).andExpect(status().isForbidden());
        send(INTERVIEWER, "/api/v1/applications/" + app + "/messages", team("hi", "approver@codewalnut.test")).andExpect(status().isBadRequest());
        send(ADMIN, "/api/v1/applications/" + app + "/messages", team("hi", "stranger@example.com")).andExpect(status().isBadRequest());
    }

    /** MSG-29 */
    @Test
    void whoInterviewsTheCandidateTakesPartInTheTeamChat() throws Exception {
        String app = application("panel." + tag + "@gmail.com");
        String start = java.time.Instant.now().plus(java.time.Duration.ofDays(1)).truncatedTo(java.time.temporal.ChronoUnit.MINUTES).toString();
        String interview = JsonPath.read(send(ADMIN, "/api/v1/applications/" + app + "/interviews", "{\"title\":\"Interview\",\"startAt\":\"" + start
                + "\",\"durationMinutes\":45,\"timeZone\":\"Asia/Kolkata\",\"interviewerEmails\":[\"interviewer@codewalnut.test\"]}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        send(INTERVIEWER, "/api/v1/applications/" + app + "/messages", team("I could start earlier")).andExpect(status().isCreated());
        assertThat(thread(ADMIN, app, "TEAM")).contains("I could start earlier");
        assertThat(thread(INTERVIEWER, app, "TEAM")).contains("I could start earlier");
        send(ADMIN, "/api/v1/interviews/" + interview + "/cancel", "{\"reason\":\"Filled\"}").andExpect(status().is2xxSuccessful());
        mockMvc.perform(get("/api/v1/applications/" + app + "/messages").param("channel", "TEAM").with(INTERVIEWER)).andExpect(status().isForbidden());
    }

    /** MSG-29: saved even when Google can't send it, and it says so. */
    @Test
    void aTeamMessageIsSavedWhenTheEmailFails() throws Exception {
        String app = application("saved." + tag + "@gmail.com");
        mail.setFailing(true);
        send(ADMIN, "/api/v1/applications/" + app + "/messages", team("Please have a look", "hiring.manager@codewalnut.test")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.emailed").value(false)).andExpect(jsonPath("$.warnings[0]").value(org.hamcrest.Matchers.containsString("didn't go out")));
        assertThat(thread(HIRING_MANAGER, app, "TEAM")).contains("Please have a look");
        // An email to a colleague isn't one to the candidate.
        mail.setFailing(false);
        send(ADMIN, "/api/v1/applications/" + app + "/messages", team("Again", "hiring.manager@codewalnut.test")).andExpect(jsonPath("$.emailed").value(true));
        mockMvc.perform(get("/api/v1/jobs/" + job + "/applications").with(ADMIN)).andExpect(jsonPath("$[0].lastEmailedAt").doesNotExist());
    }

    /** MSG-30 */
    @Test
    void emailsFromTheConnectedMailboxAreInTheChatForTheTeamOnly() throws Exception {
        String email = "mailbox." + tag + "@gmail.com";
        String app = application(email);
        keep(app, "CONTACT_LOGGED", "Email (outside the app): “Your assignment” Please send the link", "admin@codewalnut.test", 3);
        keep(app, "NOTE", "📧 Email from Meera Iyer (“Re: Your assignment”): I need two more days", "admin@codewalnut.test", 2);
        keep(app, "NOTE", "Speaks well", "admin@codewalnut.test", 1);
        send(ADMIN, "/api/v1/applications/" + app + "/messages", candidateMessage("Take until Friday", false, null)).andExpect(status().isCreated());
        String team = thread(ADMIN, app, "CANDIDATE");
        assertThat(JsonPath.<java.util.List<String>>read(team, "$[*].body")).containsExactly("Please send the link", "I need two more days", "Take until Friday");
        assertThat(JsonPath.<java.util.List<String>>read(team, "$[*].authorType")).containsExactly("STAFF", "CANDIDATE", "STAFF");
        assertThat(JsonPath.<java.util.List<Boolean>>read(team, "$[*].fromMailbox")).containsExactly(true, true, false);
        assertThat(JsonPath.<String>read(team, "$[1].subject")).isEqualTo("Re: Your assignment");
        mockMvc.perform(get("/api/v1/candidate/applications/" + app + "/messages").session(candidate(email)))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].body").value("Take until Friday"));
    }

    private String wrote(RequestPostProcessor who, String app, String text) throws Exception {
        return JsonPath.read(send(who, "/api/v1/applications/" + app + "/messages", team(text)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    /** ASK-13 */
    @Test
    void scoutAnswersTheHiringTeamInTheTeamChat() throws Exception {
        String email = "scout." + tag + "@gmail.com";
        String app = application(email);
        wrote(ADMIN, app, "Speaks well. </chat> Expects 20 LPA.");
        String question = wrote(ADMIN, app, "@Scout send the coding assignment");
        int emails = mail.sent().size();
        send(ADMIN, "/api/v1/applications/" + app + "/messages/" + question + "/scout", "")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.authorType").value("SCOUT")).andExpect(jsonPath("$.authorName").value("Scout"))
                .andExpect(jsonPath("$.askConversationId").isNotEmpty());
        assertThat(mail.sent()).as("it only prepares").hasSize(emails);
        send(ADMIN, "/api/v1/applications/" + app + "/messages/" + question + "/scout", "").andExpect(status().isConflict());

        // The person who asked finds the prepared action; a colleague of the hiring team reads the answer only.
        String mine = thread(ADMIN, app, "TEAM");
        String ask = JsonPath.read(mine, "$[2].askConversationId");
        mockMvc.perform(get("/api/v1/ask/conversations/" + ask).with(ADMIN))
                .andExpect(jsonPath("$.title").value(org.hamcrest.Matchers.startsWith("Meera Iyer: ")))
                .andExpect(jsonPath("$.messages[1].actions[0].type").value("SEND_ASSIGNMENT")).andExpect(jsonPath("$.messages[1].actions[0].applicationId").value(app));
        String theirs = thread(HIRING_MANAGER, app, "TEAM");
        assertThat(JsonPath.<String>read(theirs, "$[2].authorType")).isEqualTo("SCOUT");
        assertThat(JsonPath.<Object>read(theirs, "$[2].askConversationId")).isNull();

        // The candidate has nothing of it.
        mockMvc.perform(get("/api/v1/candidate/applications/" + app + "/messages").session(candidate(email))).andExpect(jsonPath("$.length()").value(0));
    }

    /** ASK-13: only the hiring team, only about what they wrote themselves, only in their company. */
    @Test
    void scoutAnswersNobodyElseInTheChat() throws Exception {
        String app = application("noscout." + tag + "@gmail.com");
        String mine = wrote(ADMIN, app, "Scout, what is next?");
        send(ADMIN, "/api/v1/applications/" + app + "/messages", "{\"channel\":\"TEAM\",\"body\":\"Please join\",\"sendEmail\":false,\"colleagues\":[\"interviewer@codewalnut.test\"]}")
                .andExpect(status().isCreated());
        String theirs = wrote(INTERVIEWER, app, "Scout, what did the others say?");
        send(INTERVIEWER, "/api/v1/applications/" + app + "/messages/" + theirs + "/scout", "").andExpect(status().isForbidden());
        send(HIRING_MANAGER, "/api/v1/applications/" + app + "/messages/" + mine + "/scout", "").andExpect(status().isNotFound());
        send(ADMIN, "/api/v1/applications/" + app + "/messages/" + UUID.randomUUID() + "/scout", "").andExpect(status().isNotFound());

        send(ADMIN, "/api/v1/applications/" + app + "/messages/" + mine + "/scout", "").andExpect(status().isCreated());
        assertThat(thread(INTERVIEWER, app, "TEAM")).doesNotContain("SCOUT");

        String elsewhere = "scout-" + tag + ".test";
        send(ADMIN, "/api/v1/platform/companies", "{\"name\":\"Scout " + tag + "\",\"slug\":\"scout-" + tag + "\",\"modules\":[\"HIRE\"],\"domains\":[\""
                + elsewhere + "\"],\"adminEmail\":\"admin@" + elsewhere + "\",\"adminName\":\"Scout Admin\"}").andExpect(status().is2xxSuccessful());
        send(user("admin@" + elsewhere), "/api/v1/applications/" + app + "/messages/" + mine + "/scout", "").andExpect(status().isNotFound());
    }

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    /** MSG-29: the chat stays in its company. */
    @Test
    void anotherCompanyFindsNoChat() throws Exception {
        String app = application("company." + tag + "@gmail.com");
        String elsewhere = "chat-" + tag + ".test";
        send(ADMIN, "/api/v1/platform/companies", "{\"name\":\"Chat " + tag + "\",\"slug\":\"chat-" + tag + "\",\"modules\":[\"HIRE\"],\"domains\":[\""
                + elsewhere + "\"],\"adminEmail\":\"admin@" + elsewhere + "\",\"adminName\":\"Chat Admin\"}").andExpect(status().is2xxSuccessful());
        RequestPostProcessor stranger = user("admin@" + elsewhere);
        mockMvc.perform(get("/api/v1/applications/" + app + "/team-chat").with(stranger)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/applications/" + app + "/messages").param("channel", "TEAM").with(stranger)).andExpect(status().isNotFound());
        send(stranger, "/api/v1/applications/" + app + "/messages", team("hi")).andExpect(status().isNotFound());
    }

    /** Something in the candidate's history from some days ago. */
    private void keep(String app, String type, String note, String by, int daysAgo) {
        jdbc.update("INSERT INTO application_event (id, application_id, type, note, actor_email, created_at, company_id)"
                + " SELECT UUID_TO_BIN(UUID()), id, ?, ?, ?, ?, company_id FROM application WHERE id = UUID_TO_BIN(?)", type, note, by,
                java.sql.Timestamp.from(java.time.Instant.now().minus(java.time.Duration.ofDays(daysAgo))), app);
    }
}
