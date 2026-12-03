package com.erp.ticketing.assignment;

import com.erp.ticketing.integration.notification.DeliveryOutcome;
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
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Assignment rules (guide section 8): automatic assignment by department mode, the reason required to reassign,
 * and the unassigned-ticket alert. Real Flyway-migrated database, notification-service mocked; each test rolls back.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = {
        "app.notification-service.enabled=true",
        "app.notification-service.poll-interval-ms=3600000"
})
class AssignmentIT {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private JwtService jwt;
    @Autowired
    private NotificationOutboxRepository outbox;
    @Autowired
    private UnassignedTicketAlertJob alertJob;

    @MockBean
    private NotificationServiceClient client;

    private final String admin = "admin-" + UUID.randomUUID();
    private long software;
    private long bug;
    private long uiBug;

    @BeforeEach
    void catalog() throws Exception {
        when(client.sendEmail(any(), any())).thenReturn(DeliveryOutcome.accepted(200, "SENT"));
        software = idOf(read("/api/helpdesk/departments"), "departmentName", "Software");
        bug = idOf(read("/api/helpdesk/admin/departments/" + software + "/ticket-types"), "name", "Bug / Defect");
        uiBug = idOf(read("/api/helpdesk/categories?typeId=" + bug), "name", "UI Bug");
    }

    // ------------------------------------------------------------------ automatic assignment

    @Test
    void manualModeLeavesNewTicketsInTheQueue() throws Exception {
        member("agent", false);

        assertThat(createTicket().get("assigneeId").isNull()).isTrue();
    }

    @Test
    void roundRobinTakesMembersInTurn() throws Exception {
        long first = member("first", false);
        long second = member("second", false);
        setDepartment("{\"assignmentMode\": \"ROUND_ROBIN\"}");

        List<Long> assignees = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            assignees.add(createTicket().get("assigneeId").asLong());
        }

        assertThat(assignees).containsExactly(first, second, first);
    }

    @Test
    void leastLoadedPicksTheMemberWithFewestOpenTickets() throws Exception {
        long busy = member("busy", false);
        long free = member("free", false);
        for (int i = 0; i < 2; i++) {
            long ticket = createTicket().get("id").asLong();
            update(ticket, "{\"assigneeId\": " + busy + "}").andExpect(status().isOk());
        }
        setDepartment("{\"assignmentMode\": \"LEAST_LOADED\"}");

        assertThat(createTicket().get("assigneeId").asLong()).isEqualTo(free);
    }

    @Test
    void anAutoAssignedHandlerIsEmailed() throws Exception {
        long agent = member("agent", false);
        setDepartment("{\"assignmentMode\": \"ROUND_ROBIN\"}");

        long ticket = createTicket().get("id").asLong();

        assertThat(rows(ticket, NotificationEventType.TICKET_ASSIGNED)).extracting(NotificationOutbox::getRecipientUserId)
                .containsExactly(agent);
    }

    // ------------------------------------------------------------------ reassignment reason

    @Test
    void reassigningNeedsAReasonButAFirstAssignmentDoesNot() throws Exception {
        long first = member("first", false);
        long second = member("second", false);
        long ticket = createTicket().get("id").asLong();

        update(ticket, "{\"assigneeId\": " + first + "}").andExpect(status().isOk());
        update(ticket, "{\"assigneeId\": " + second + "}").andExpect(status().isBadRequest());
        update(ticket, "{\"assigneeId\": " + second + ", \"reason\": \"First is on leave\"}").andExpect(status().isOk());

        JsonNode history = json.readTree(mvc.perform(get("/api/helpdesk/tickets/{id}/assignments", ticket)
                        .header("Authorization", bearer(admin, "ADMIN")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(history.toString()).contains("First is on leave");
    }

    @Test
    void movingToAnotherDepartmentNeedsAReason() throws Exception {
        long ticket = createTicket().get("id").asLong();
        long hr = idOf(read("/api/helpdesk/departments"), "departmentName", "HR");

        update(ticket, "{\"departmentId\": " + hr + "}").andExpect(status().isBadRequest());
        update(ticket, "{\"departmentId\": " + hr + ", \"reason\": \"An HR matter\"}").andExpect(status().isOk());
    }

    @Test
    void bulkReassignmentCarriesItsReason() throws Exception {
        long first = member("first", false);
        long second = member("second", false);
        long ticket = createTicket().get("id").asLong();
        update(ticket, "{\"assigneeId\": " + first + "}").andExpect(status().isOk());

        JsonNode without = bulk("{\"ticketIds\": [" + ticket + "], \"action\": \"ASSIGN_AGENT\", \"value\": " + second + "}");
        assertThat(without.get("results").get(0).get("success").asBoolean()).isFalse();

        JsonNode with = bulk("{\"ticketIds\": [" + ticket + "], \"action\": \"ASSIGN_AGENT\", \"value\": " + second
                + ", \"reason\": \"Rebalancing\"}");
        assertThat(with.get("results").get(0).get("success").asBoolean()).isTrue();
    }

    // ------------------------------------------------------------------ a plain employee as handler

    @Test
    void anEmployeeAssignedByAnAdminCanSeeAndWorkTheTicket() throws Exception {
        String worker = "emp-" + UUID.randomUUID();
        long workerId = json.readTree(mvc.perform(get("/api/helpdesk/me").header("Authorization", bearer(worker, "REQUESTER")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        String bystander = "other-" + UUID.randomUUID();
        long ticket = createTicket().get("id").asLong();

        mvc.perform(get("/api/helpdesk/tickets/{id}", ticket).header("Authorization", bearer(worker, "REQUESTER")))
                .andExpect(status().isNotFound());
        update(ticket, "{\"assigneeId\": " + workerId + "}").andExpect(status().isOk());

        mvc.perform(get("/api/helpdesk/tickets/{id}", ticket).header("Authorization", bearer(worker, "REQUESTER")))
                .andExpect(status().isOk());
        JsonNode mine = json.readTree(mvc.perform(get("/api/helpdesk/tickets").param("assigneeId", String.valueOf(workerId))
                        .header("Authorization", bearer(worker, "REQUESTER")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(mine.get("content")).extracting(n -> n.get("id").asLong()).containsExactly(ticket);

        workAs(worker, ticket, "{\"status\": \"IN_PROGRESS\"}").andExpect(status().isOk());
        workAs(worker, ticket, "{\"status\": \"RESOLVED\", \"resolutionCode\": \"FIXED\", \"resolutionSummary\": \"Done\"}")
                .andExpect(status().isOk());
        // Still no triage rights.
        workAs(worker, ticket, "{\"priority\": \"P1\"}").andExpect(status().isForbidden());
        workAs(bystander, ticket, "{\"status\": \"CLOSED\"}").andExpect(status().isNotFound());
        workAs(worker, ticket, "{\"status\": \"CLOSED\"}").andExpect(status().isOk());
    }

    private ResultActions workAs(String login, long ticketId, String body) throws Exception {
        return mvc.perform(put("/api/helpdesk/tickets/{id}", ticketId).header("Authorization", bearer(login, "REQUESTER"))
                .contentType("application/json").content(body));
    }

    // ------------------------------------------------------------------ unassigned alert

    @Test
    void leadsAndManagerAreAlertedOnceAboutAnUnassignedTicket() throws Exception {
        long lead = member("lead", true);
        long manager = member("manager", false);
        member("plain", false);
        setDepartment("{\"unassignedAlertMinutes\": 30, \"managerId\": " + manager + "}");
        long ticket = createTicket().get("id").asLong();
        Instant now = Instant.now();

        assertThat(alertJob.scan(now.plus(Duration.ofMinutes(10)))).as("not yet due").isZero();
        assertThat(rows(ticket, NotificationEventType.TICKET_UNASSIGNED)).isEmpty();

        alertJob.scan(now.plus(Duration.ofMinutes(31)));
        assertThat(rows(ticket, NotificationEventType.TICKET_UNASSIGNED)).extracting(NotificationOutbox::getRecipientUserId)
                .containsExactlyInAnyOrder(lead, manager);

        alertJob.scan(now.plus(Duration.ofMinutes(90)));
        assertThat(rows(ticket, NotificationEventType.TICKET_UNASSIGNED)).as("only once").hasSize(2);
    }

    @Test
    void anAssignedTicketOrADepartmentWithoutTheSettingIsNotAlerted() throws Exception {
        member("lead", true);
        long agent = member("agent", false);
        long notAlerted = createTicket().get("id").asLong();
        assertThat(alertJob.scan(Instant.now().plus(Duration.ofDays(1)))).as("no alert time set").isZero();

        setDepartment("{\"unassignedAlertMinutes\": 5}");
        long assigned = createTicket().get("id").asLong();
        update(assigned, "{\"assigneeId\": " + agent + "}").andExpect(status().isOk());
        alertJob.scan(Instant.now().plus(Duration.ofHours(1)));

        assertThat(rows(assigned, NotificationEventType.TICKET_UNASSIGNED)).isEmpty();
        assertThat(rows(notAlerted, NotificationEventType.TICKET_UNASSIGNED)).as("unassigned, so alerted now").hasSize(1);
    }

    // ------------------------------------------------------------------ helpers

    private long member(String prefix, boolean lead) throws Exception {
        String login = prefix + "-" + UUID.randomUUID();
        long id = json.readTree(mvc.perform(get("/api/helpdesk/me").header("Authorization", bearer(login, "AGENT")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(post("/api/helpdesk/departments/{id}/members", software).header("Authorization", bearer(admin, "ADMIN"))
                        .contentType("application/json").content("{\"userId\": " + id + ", \"isLead\": " + lead + "}"))
                .andExpect(status().isCreated());
        return id;
    }

    private void setDepartment(String body) throws Exception {
        mvc.perform(put("/api/helpdesk/departments/{id}", software).header("Authorization", bearer(admin, "ADMIN"))
                .contentType("application/json").content(body)).andExpect(status().isOk());
    }

    private JsonNode createTicket() throws Exception {
        String requester = "req-" + UUID.randomUUID();
        return json.readTree(mvc.perform(post("/api/helpdesk/tickets").header("Authorization", bearer(requester, "REQUESTER"))
                        .contentType("application/json")
                        .content("{\"departmentId\": " + software + ", \"typeId\": " + bug + ", \"categoryId\": " + uiBug
                                + ", \"title\": \"t\", \"description\": \"d\", \"priority\": \"P3\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    private ResultActions update(long ticketId, String body) throws Exception {
        return mvc.perform(put("/api/helpdesk/tickets/{id}", ticketId).header("Authorization", bearer(admin, "ADMIN"))
                .contentType("application/json").content(body));
    }

    private JsonNode bulk(String body) throws Exception {
        return json.readTree(mvc.perform(post("/api/helpdesk/tickets/bulk-action").header("Authorization", bearer(admin, "ADMIN"))
                        .contentType("application/json").content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private List<NotificationOutbox> rows(long ticketId, NotificationEventType type) {
        outbox.flush();
        return outbox.findByTicketIdOrderByIdAsc(ticketId).stream().filter(r -> r.getEventType() == type).toList();
    }

    private JsonNode read(String url) throws Exception {
        return json.readTree(mvc.perform(get(url).header("Authorization", bearer(admin, "ADMIN")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private static long idOf(JsonNode array, String field, String value) {
        for (JsonNode node : array) {
            if (value.equals(node.get(field).asText())) {
                return node.get("id").asLong();
            }
        }
        throw new AssertionError(value + " not found in " + array);
    }

    private String bearer(String login, String role) {
        return "Bearer " + jwt.generateToken(login, login + "@example.com", login, Set.of(role));
    }
}
