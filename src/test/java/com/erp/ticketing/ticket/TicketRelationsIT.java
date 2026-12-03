package com.erp.ticketing.ticket;

import com.erp.ticketing.department.model.Department;
import com.erp.ticketing.department.repository.DepartmentRepository;
import com.erp.ticketing.integration.notification.DeliveryOutcome;
import com.erp.ticketing.user.model.User;
import com.erp.ticketing.user.repository.UserRepository;
import com.erp.ticketing.integration.notification.NotificationEventType;
import com.erp.ticketing.integration.notification.NotificationServiceClient;
import com.erp.ticketing.integration.notification.model.NotificationOutbox;
import com.erp.ticketing.integration.notification.repository.NotificationOutboxRepository;
import com.erp.ticketing.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Pending Internal, watchers, links between tickets and the aging report (guide sections 6, 11, 14). Real
 * Flyway-migrated database, notification-service mocked; each test rolls back.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = {
        "app.notification-service.enabled=true",
        "app.notification-service.poll-interval-ms=3600000"
})
class TicketRelationsIT {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private JwtService jwt;
    @Autowired
    private NotificationOutboxRepository outbox;
    @Autowired
    private DepartmentRepository departments;
    @Autowired
    private UserRepository users;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockBean
    private NotificationServiceClient client;

    private final String admin = "admin-" + UUID.randomUUID();
    private long software;
    private long bug;
    private long uiBug;

    @BeforeEach
    void catalog() throws Exception {
        when(client.sendEmail(any(), any())).thenReturn(DeliveryOutcome.accepted(200, "SENT"));
        software = idOf(read("/api/helpdesk/departments", admin, "ADMIN"), "departmentName", "Software");
        bug = idOf(read("/api/helpdesk/admin/departments/" + software + "/ticket-types", admin, "ADMIN"), "name", "Bug / Defect");
        uiBug = idOf(read("/api/helpdesk/categories?typeId=" + bug, admin, "ADMIN"), "name", "UI Bug");
    }

    // ------------------------------------------------------------------ Pending Internal

    @Test
    void pendingInternalIsAWaitingStateThatDoesNotPauseTheSlaByDefault() throws Exception {
        long ticket = createTicket(user("req"), "P3");
        update(ticket, "{\"status\": \"WAITING_INTERNAL\"}").andExpect(status().isBadRequest());

        update(ticket, "{\"status\": \"IN_PROGRESS\"}").andExpect(status().isOk());
        JsonNode waiting = body(update(ticket, "{\"status\": \"WAITING_INTERNAL\"}").andExpect(status().isOk()));
        assertThat(waiting.get("status").asText()).isEqualTo("WAITING_INTERNAL");
        assertThat(waiting.get("slaStatus").asText()).isNotEqualTo("PAUSED");

        update(ticket, "{\"status\": \"IN_PROGRESS\"}").andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ watchers

    @Test
    void aWatcherCanSeeTheTicketAndStopWatching() throws Exception {
        long ticket = createTicket(user("req"), "P3");
        String colleague = user("colleague");
        long colleagueId = me(colleague, "REQUESTER");

        mvc.perform(get("/api/helpdesk/tickets/{id}", ticket).header("Authorization", bearer(colleague, "REQUESTER")))
                .andExpect(status().isNotFound());

        JsonNode watchers = body(mvc.perform(post("/api/helpdesk/tickets/{id}/watchers", ticket)
                .header("Authorization", bearer(admin, "ADMIN")).contentType("application/json")
                .content("{\"userId\": " + colleagueId + "}")).andExpect(status().isOk()));
        assertThat(watchers.findValuesAsText("userId")).containsExactly(String.valueOf(colleagueId));

        mvc.perform(get("/api/helpdesk/tickets/{id}", ticket).header("Authorization", bearer(colleague, "REQUESTER")))
                .andExpect(status().isOk());
        JsonNode list = body(mvc.perform(get("/api/helpdesk/tickets").header("Authorization", bearer(colleague, "REQUESTER")))
                .andExpect(status().isOk()));
        assertThat(list.get("content").findValuesAsText("id")).contains(String.valueOf(ticket));

        mvc.perform(delete("/api/helpdesk/tickets/{id}/watchers/{userId}", ticket, colleagueId)
                .header("Authorization", bearer(colleague, "REQUESTER"))).andExpect(status().isOk());
        mvc.perform(get("/api/helpdesk/tickets/{id}", ticket).header("Authorization", bearer(colleague, "REQUESTER")))
                .andExpect(status().isNotFound());
    }

    @Test
    void requestersWatchOnlyThemselves() throws Exception {
        String requester = user("req");
        long ticket = createTicket(requester, "P3");
        long other = me(user("other"), "REQUESTER");

        mvc.perform(post("/api/helpdesk/tickets/{id}/watchers", ticket).header("Authorization", bearer(requester, "REQUESTER"))
                .contentType("application/json").content("{\"userId\": " + other + "}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/helpdesk/tickets/{id}/watchers", ticket).header("Authorization", bearer(requester, "REQUESTER")))
                .andExpect(status().isOk());
    }

    @Test
    void aRestrictedTicketTakesNoWatcherWhoCannotAlreadySeeIt() throws Exception {
        long relations = idOf(read("/api/helpdesk/admin/departments/" + department("HR") + "/ticket-types", admin, "ADMIN"),
                "name", "Employee Relations");
        long grievance = idOf(read("/api/helpdesk/categories?typeId=" + relations, admin, "ADMIN"), "name", "Grievance");
        long ticket = body(mvc.perform(post("/api/helpdesk/tickets").header("Authorization", bearer(user("req"), "REQUESTER"))
                .contentType("application/json")
                .content("{\"departmentId\": " + department("HR") + ", \"typeId\": " + relations + ", \"categoryId\": " + grievance
                        + ", \"title\": \"t\", \"description\": \"d\", \"priority\": \"P3\"}"))
                .andExpect(status().isCreated())).get("id").asLong();
        long outsider = me(user("outsider"), "REQUESTER");
        // HR's department head sees the department's RESTRICTED tickets, but cannot widen that to an
        // outsider by watching. A head's department is their identity department, linked to HR here.
        String identityDepartment = "Human Resources " + UUID.randomUUID();
        Department hr = departments.findById(department("HR")).orElseThrow();
        hr.setIdentityDepartment(identityDepartment);
        departments.saveAndFlush(hr);
        String lead = user("lead");
        long leadId = me(lead, "AGENT");
        // Committed on its own: the helpdesk reads users in a separate transaction.
        TransactionTemplate committed = new TransactionTemplate(transactionManager);
        committed.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        committed.executeWithoutResult(s -> {
            User leadUser = users.findById(leadId).orElseThrow();
            leadUser.setHomeDepartment(identityDepartment);
            leadUser.setHomeDepartmentCheckedAt(Instant.now());
            users.save(leadUser);
        });

        mvc.perform(post("/api/helpdesk/tickets/{id}/watchers", ticket).header("Authorization", bearer(lead, "AGENT"))
                .contentType("application/json").content("{\"userId\": " + outsider + "}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/helpdesk/tickets/{id}/watchers", ticket).header("Authorization", bearer(lead, "AGENT")))
                .andExpect(status().isOk());
    }

    @Test
    void watchersAreEmailedWhenTheTicketIsResolved() throws Exception {
        long ticket = createTicket(user("req"), "P3");
        long colleague = me(user("colleague"), "REQUESTER");
        mvc.perform(post("/api/helpdesk/tickets/{id}/watchers", ticket).header("Authorization", bearer(admin, "ADMIN"))
                .contentType("application/json").content("{\"userId\": " + colleague + "}")).andExpect(status().isOk());

        update(ticket, "{\"status\": \"IN_PROGRESS\"}").andExpect(status().isOk());
        update(ticket, "{\"status\": \"RESOLVED\", \"resolutionCode\": \"FIXED\", \"resolutionSummary\": \"Done\"}")
                .andExpect(status().isOk());

        outbox.flush();
        List<NotificationOutbox> resolved = outbox.findByTicketIdOrderByIdAsc(ticket).stream()
                .filter(r -> r.getEventType() == NotificationEventType.TICKET_RESOLVED).toList();
        assertThat(resolved).extracting(NotificationOutbox::getRecipientUserId).contains(colleague);
    }

    // ------------------------------------------------------------------ links

    @Test
    void aDuplicateLinkShowsFromBothSidesAndCannotBeReversed() throws Exception {
        long a = createTicket(user("req"), "P3");
        long b = createTicket(user("req"), "P3");
        String bNumber = read("/api/helpdesk/tickets/" + b, admin, "ADMIN").get("ticketNumber").asText();

        JsonNode fromA = body(link(a, "{\"relation\": \"DUPLICATE_OF\", \"relatedTicketNumber\": \"" + bNumber + "\"}")
                .andExpect(status().isOk()));
        assertThat(fromA.get(0).get("relation").asText()).isEqualTo("DUPLICATE_OF");
        assertThat(fromA.get(0).get("ticketId").asLong()).isEqualTo(b);

        JsonNode fromB = read("/api/helpdesk/tickets/" + b + "/links", admin, "ADMIN");
        assertThat(fromB.get(0).get("relation").asText()).isEqualTo("DUPLICATED_BY");
        assertThat(fromB.get(0).get("ticketId").asLong()).isEqualTo(a);

        link(b, "{\"relation\": \"DUPLICATE_OF\", \"relatedTicketId\": " + a + "}").andExpect(status().isBadRequest());
        link(a, "{\"relation\": \"RELATES_TO\", \"relatedTicketId\": " + a + "}").andExpect(status().isBadRequest());

        long linkId = fromA.get(0).get("id").asLong();
        mvc.perform(delete("/api/helpdesk/tickets/{id}/links/{linkId}", b, linkId).header("Authorization", bearer(admin, "ADMIN")))
                .andExpect(status().isOk());
        assertThat(read("/api/helpdesk/tickets/" + a + "/links", admin, "ADMIN")).isEmpty();
    }

    @Test
    void blockedByIsStoredAsTheOtherTicketBlockingThisOne() throws Exception {
        long a = createTicket(user("req"), "P3");
        long b = createTicket(user("req"), "P3");

        link(a, "{\"relation\": \"BLOCKED_BY\", \"relatedTicketId\": " + b + "}").andExpect(status().isOk());

        assertThat(read("/api/helpdesk/tickets/" + b + "/links", admin, "ADMIN").get(0).get("relation").asText())
                .isEqualTo("BLOCKS");
    }

    @Test
    void requestersCannotLinkAndUnseenTicketsCannotBeLinked() throws Exception {
        String requester = user("req");
        long mine = createTicket(requester, "P3");
        long notMine = createTicket(user("someone"), "P3");

        mvc.perform(post("/api/helpdesk/tickets/{id}/links", mine).header("Authorization", bearer(requester, "REQUESTER"))
                        .contentType("application/json").content("{\"relation\": \"RELATES_TO\", \"relatedTicketId\": " + notMine + "}"))
                .andExpect(status().isBadRequest());

        // A legacy helpdesk agent (identity key feature.helpdesk.agent, nothing else) sees neither ticket.
        String outsideAgent = user("agent");
        mvc.perform(post("/api/helpdesk/tickets/{id}/links", mine).header("Authorization",
                        "Bearer " + jwt.generateIdentityToken(outsideAgent, outsideAgent + "@example.com", outsideAgent,
                                Set.of("ROLE_EMPLOYEE"), Set.of("page.helpdesk", "feature.helpdesk.agent")))
                        .contentType("application/json").content("{\"relation\": \"RELATES_TO\", \"relatedTicketId\": " + notMine + "}"))
                .andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ aging report

    @Test
    void agingCountsOpenTicketsByBand() throws Exception {
        JsonNode before = read("/api/helpdesk/reports/aging?departmentId=" + software, admin, "ADMIN");
        assertThat(before.findValuesAsText("band")).containsExactly("0-1", "2-3", "4-7", "8-14", "15+");

        createTicket(user("req"), "P3");
        long cancelled = createTicket(user("req"), "P3");
        update(cancelled, "{\"status\": \"CANCELLED\", \"reason\": \"Raised twice\"}").andExpect(status().isOk());

        JsonNode after = read("/api/helpdesk/reports/aging?departmentId=" + software, admin, "ADMIN");
        assertThat(after.get(0).get("count").asLong() - before.get(0).get("count").asLong())
                .as("one new open ticket; the cancelled one is not backlog").isEqualTo(1);
    }

    // ------------------------------------------------------------------ helpers

    private long createTicket(String login, String priority) throws Exception {
        return body(mvc.perform(post("/api/helpdesk/tickets").header("Authorization", bearer(login, "REQUESTER"))
                .contentType("application/json")
                .content("{\"departmentId\": " + software + ", \"typeId\": " + bug + ", \"categoryId\": " + uiBug
                        + ", \"title\": \"t\", \"description\": \"d\", \"priority\": \"" + priority + "\"}"))
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private ResultActions update(long ticketId, String body) throws Exception {
        return mvc.perform(put("/api/helpdesk/tickets/{id}", ticketId).header("Authorization", bearer(admin, "ADMIN"))
                .contentType("application/json").content(body));
    }

    private ResultActions link(long ticketId, String body) throws Exception {
        return mvc.perform(post("/api/helpdesk/tickets/{id}/links", ticketId).header("Authorization", bearer(admin, "ADMIN"))
                .contentType("application/json").content(body));
    }

    private long department(String name) throws Exception {
        return idOf(read("/api/helpdesk/departments", admin, "ADMIN"), "departmentName", name);
    }

    private long me(String login, String role) throws Exception {
        return read("/api/helpdesk/me", login, role).get("id").asLong();
    }

    private JsonNode read(String url, String login, String role) throws Exception {
        return body(mvc.perform(get(url).header("Authorization", bearer(login, role))).andExpect(status().isOk()));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private static long idOf(JsonNode array, String field, String value) {
        for (JsonNode node : array) {
            if (value.equals(node.get(field).asText())) {
                return node.get("id").asLong();
            }
        }
        throw new AssertionError(value + " not found in " + array);
    }

    private static String user(String prefix) {
        return prefix + "-" + UUID.randomUUID();
    }

    private String bearer(String login, String role) {
        return "Bearer " + jwt.generateToken(login, login + "@example.com", login, Set.of(role));
    }
}
