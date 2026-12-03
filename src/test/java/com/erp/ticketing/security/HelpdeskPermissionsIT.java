package com.erp.ticketing.security;

import com.erp.ticketing.department.model.Department;
import com.erp.ticketing.department.repository.DepartmentRepository;
import com.erp.ticketing.user.model.User;
import com.erp.ticketing.user.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The helpdesk permission keys (identity-service V52), with identity-shaped tokens:
 * everyone sees what they raised and what is assigned to them; department heads see their
 * department's tickets; View All sees everything; assign, reassign, status and each settings area
 * need their own key. Real Flyway-migrated database; each test rolls back.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class HelpdeskPermissionsIT {

    private static final String VIEW_DEPARTMENT = "feature.helpdesk.ticket.view.department";
    private static final String ASSIGN_DEPARTMENT = "feature.helpdesk.ticket.assign.department";
    private static final String VIEW_ALL = "feature.helpdesk.ticket.view.all";
    private static final String ASSIGN = "feature.helpdesk.ticket.assign";
    private static final String REASSIGN = "feature.helpdesk.ticket.reassign";
    private static final String STATUS = "feature.helpdesk.ticket.status";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private JwtService jwt;
    @Autowired
    private DepartmentRepository departments;
    @Autowired
    private UserRepository users;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private final String admin = "admin-" + UUID.randomUUID();
    /** Unique per test, so the shared database's other rows never match. */
    private final String itName = "Information Technology " + UUID.randomUUID();
    private long software;
    private long hr;
    private long bug;
    private long uiBug;
    private long relations;
    private long grievance;

    @BeforeEach
    void catalog() throws Exception {
        software = idOf(read("/api/helpdesk/departments"), "departmentName", "Software");
        hr = idOf(read("/api/helpdesk/departments"), "departmentName", "HR");
        bug = idOf(read("/api/helpdesk/admin/departments/" + software + "/ticket-types"), "name", "Bug / Defect");
        uiBug = idOf(read("/api/helpdesk/categories?typeId=" + bug), "name", "UI Bug");
        relations = idOf(read("/api/helpdesk/admin/departments/" + hr + "/ticket-types"), "name", "Employee Relations");
        grievance = idOf(read("/api/helpdesk/categories?typeId=" + relations), "name", "Grievance");
        // The Software helpdesk department serves the identity department "Information Technology ...".
        Department sw = departments.findById(software).orElseThrow();
        sw.setIdentityDepartment(itName);
        departments.saveAndFlush(sw);
    }

    // ------------------------------------------------------------------ visibility

    @Test
    void anEmployeeSeesOnlyWhatTheyRaisedAndWhatIsAssignedToThem() throws Exception {
        String raiser = employee("raiser", itName);
        String colleague = employee("colleague", itName);
        String worker = employee("worker", itName);
        long mine = raise(raiser, software);
        long colleagues = raise(colleague, software);
        long assigned = raise(colleague, software);
        assign(assigned, idOf(worker));

        assertThat(listIds(raiser, "")).contains(mine).doesNotContain(colleagues, assigned);
        view(raiser, colleagues).andExpect(status().isNotFound());
        assertThat(listIds(worker, "")).contains(assigned).doesNotContain(mine, colleagues);
        view(worker, assigned).andExpect(status().isOk());
    }

    @Test
    void aDepartmentHeadSeesTheirDepartmentsTicketsAndNoOtherDepartments() throws Exception {
        String head = person("head", itName, VIEW_DEPARTMENT);
        String requester = employee("req", "Sales");
        long softwareTicket = raise(requester, software);
        long hrTicket = raiseHr(requester);

        view(head, softwareTicket).andExpect(status().isOk());
        view(head, hrTicket).andExpect(status().isNotFound());
        List<Long> department = listIds(head, "myDepartment=true");
        assertThat(department).contains(softwareTicket).doesNotContain(hrTicket);

        // A plain colleague in the same identity department does not.
        view(employee("plain", itName), softwareTicket).andExpect(status().isNotFound());
    }

    @Test
    void aHeadWhoseDepartmentIsNotLinkedOrMissingSeesNoDepartmentTickets() throws Exception {
        String requester = employee("req", "Sales");
        long softwareTicket = raise(requester, software);

        view(person("unlinked", "Marketing " + UUID.randomUUID(), VIEW_DEPARTMENT), softwareTicket)
                .andExpect(status().isNotFound());
        view(person("nodept", null, VIEW_DEPARTMENT), softwareTicket).andExpect(status().isNotFound());
    }

    @Test
    void viewAllSeesEveryStandardTicket() throws Exception {
        long softwareTicket = raise(employee("req", "Sales"), software);
        view(person("viewer", null, VIEW_ALL), softwareTicket).andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ changes

    @Test
    void assigningNeedsTheAssignKeyAndReassigningTheReassignKey() throws Exception {
        long ticket = raise(employee("req", "Sales"), software);
        long first = idOf(employee("first", itName));
        long second = idOf(employee("second", itName));

        String viewer = person("viewer", null, VIEW_ALL);
        update(viewer, ticket, "{\"assigneeId\": " + first + "}").andExpect(status().isForbidden());

        String assigner = person("assigner", null, VIEW_ALL, ASSIGN);
        update(assigner, ticket, "{\"assigneeId\": " + first + "}").andExpect(status().isOk());
        update(assigner, ticket, "{\"assigneeId\": " + second + ", \"reason\": \"swap\"}").andExpect(status().isForbidden());

        String reassigner = person("reassigner", null, VIEW_ALL, REASSIGN);
        update(reassigner, ticket, "{\"assigneeId\": " + second + ", \"reason\": \"swap\"}").andExpect(status().isOk());
    }

    @Test
    void aDepartmentHeadAssignsAndReassignsOnlyTheirDepartmentsTickets() throws Exception {
        String head = person("head", itName, VIEW_DEPARTMENT, ASSIGN_DEPARTMENT);
        String requester = employee("req", "Sales");
        long softwareTicket = raise(requester, software);
        long hrTicket = raiseHr(requester);
        long first = idOf(employee("first", itName));
        long second = idOf(employee("second", itName));

        update(head, softwareTicket, "{\"assigneeId\": " + first + "}").andExpect(status().isOk());
        update(head, softwareTicket, "{\"assigneeId\": " + second + ", \"reason\": \"rebalancing\"}").andExpect(status().isOk());
        // The HR ticket is not theirs to see, so it does not exist for them.
        update(head, hrTicket, "{\"assigneeId\": " + first + "}").andExpect(status().isNotFound());

        // Seeing the department is not enough to assign in it.
        String viewOnly = person("viewonly", itName, VIEW_DEPARTMENT);
        update(viewOnly, softwareTicket, "{\"assigneeId\": " + first + ", \"reason\": \"x\"}").andExpect(status().isForbidden());
    }

    @Test
    void onlyTheAssigneeOrTheStatusKeyMovesTheStatus() throws Exception {
        long ticket = raise(employee("req", "Sales"), software);
        String worker = employee("worker", itName);
        assign(ticket, idOf(worker));

        update(person("viewer", null, VIEW_ALL), ticket, "{\"status\": \"IN_PROGRESS\"}").andExpect(status().isForbidden());
        update(worker, ticket, "{\"status\": \"IN_PROGRESS\"}").andExpect(status().isOk());
        update(person("supervisor", null, VIEW_ALL, STATUS), ticket, "{\"status\": \"WAITING_INTERNAL\"}")
                .andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ module areas

    @Test
    void raisingATicketNeedsTheCreateKey() throws Exception {
        String login = "nocreate-" + UUID.randomUUID();
        mvc.perform(post("/api/helpdesk/tickets").header("Authorization", token(login, Set.of("page.helpdesk")))
                        .contentType("application/json").content(ticketBody(software)))
                .andExpect(status().isForbidden());
    }

    @Test
    void eachSettingsAreaAndTheDashboardNeedTheirOwnKey() throws Exception {
        String departmentsOnly = person("departments", null, "feature.helpdesk.settings.departments");
        mvc.perform(get("/api/helpdesk/admin/sla-policies").header("Authorization", tokenFor(departmentsOnly)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/helpdesk/admin/identity-departments").header("Authorization", tokenFor(departmentsOnly)))
                .andExpect(status().isOk());

        String slaOnly = person("sla", null, "feature.helpdesk.settings.sla");
        mvc.perform(get("/api/helpdesk/admin/sla-policies").header("Authorization", tokenFor(slaOnly)))
                .andExpect(status().isOk());

        mvc.perform(get("/api/helpdesk/reports/summary").header("Authorization", tokenFor(slaOnly)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/helpdesk/reports/summary").header("Authorization",
                        tokenFor(person("dash", null, "feature.helpdesk.dashboard.view"))))
                .andExpect(status().isOk());
    }

    @Test
    void meReportsTheKeysAndTheDepartmentsAHeadHeads() throws Exception {
        String head = person("head", itName, VIEW_DEPARTMENT);
        mvc.perform(get("/api/helpdesk/me").header("Authorization", tokenFor(head)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.permissions[?(@ == '" + VIEW_DEPARTMENT + "')]").exists())
                .andExpect(jsonPath("$.homeDepartment").value(itName))
                .andExpect(jsonPath("$.headedDepartments[0].id").value(software));

        String plain = employee("plain", itName);
        mvc.perform(get("/api/helpdesk/me").header("Authorization", tokenFor(plain)))
                .andExpect(jsonPath("$.headedDepartments").isEmpty())
                .andExpect(jsonPath("$.permissions[?(@ == '" + VIEW_ALL + "')]").doesNotExist());
    }

    // ------------------------------------------------------------------ helpers

    /** Logins mapped to the keys their tokens carry. */
    private final java.util.Map<String, Set<String>> keys = new java.util.HashMap<>();

    private String employee(String prefix, String identityDepartment) throws Exception {
        return person(prefix, identityDepartment);
    }

    /** A person with an identity department (null = none) and the given helpdesk keys on top of an employee's. */
    private String person(String prefix, String identityDepartment, String... extraKeys) throws Exception {
        String login = prefix + "-" + UUID.randomUUID();
        Set<String> granted = new HashSet<>(Set.of("module.helpdesk", "page.helpdesk", "feature.helpdesk.ticket.create"));
        granted.addAll(List.of(extraKeys));
        keys.put(login, granted);
        long id = idOf(login);
        // Committed on its own: the helpdesk reads users in a separate transaction, which would not
        // see a change made inside this test's (rolled back) transaction.
        committed().executeWithoutResult(s -> {
            User user = users.findById(id).orElseThrow();
            user.setHomeDepartment(identityDepartment);
            user.setHomeDepartmentCheckedAt(Instant.now());
            users.save(user);
        });
        return login;
    }

    private TransactionTemplate committed() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    private long idOf(String login) throws Exception {
        return json.readTree(mvc.perform(get("/api/helpdesk/me").header("Authorization", tokenFor(login)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private String tokenFor(String login) {
        return token(login, keys.getOrDefault(login, Set.of("page.helpdesk")));
    }

    private String token(String login, Set<String> permissions) {
        return "Bearer " + jwt.generateIdentityToken(login, login + "@example.com", login, Set.of("ROLE_EMPLOYEE"), permissions);
    }

    private long raise(String login, long departmentId) throws Exception {
        return json.readTree(mvc.perform(post("/api/helpdesk/tickets").header("Authorization", tokenFor(login))
                        .contentType("application/json").content(ticketBody(departmentId)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private long raiseHr(String login) throws Exception {
        return json.readTree(mvc.perform(post("/api/helpdesk/tickets").header("Authorization", tokenFor(login))
                        .contentType("application/json")
                        .content("{\"departmentId\": " + hr + ", \"typeId\": " + relations + ", \"categoryId\": " + grievance
                                + ", \"title\": \"t\", \"description\": \"d\", \"priority\": \"P3\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private String ticketBody(long departmentId) {
        return "{\"departmentId\": " + departmentId + ", \"typeId\": " + bug + ", \"categoryId\": " + uiBug
                + ", \"title\": \"t\", \"description\": \"d\", \"priority\": \"P3\"}";
    }

    private void assign(long ticket, long userId) throws Exception {
        mvc.perform(put("/api/helpdesk/tickets/{id}", ticket).header("Authorization", adminToken())
                .contentType("application/json").content("{\"assigneeId\": " + userId + "}")).andExpect(status().isOk());
    }

    private ResultActions update(String login, long ticket, String body) throws Exception {
        return mvc.perform(put("/api/helpdesk/tickets/{id}", ticket).header("Authorization", tokenFor(login))
                .contentType("application/json").content(body));
    }

    private ResultActions view(String login, long ticket) throws Exception {
        return mvc.perform(get("/api/helpdesk/tickets/{id}", ticket).header("Authorization", tokenFor(login)));
    }

    private List<Long> listIds(String login, String query) throws Exception {
        JsonNode page = json.readTree(mvc.perform(get("/api/helpdesk/tickets?size=200&" + query)
                        .header("Authorization", tokenFor(login)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        List<Long> ids = new ArrayList<>();
        page.get("content").forEach(n -> ids.add(n.get("id").asLong()));
        return ids;
    }

    private JsonNode read(String url) throws Exception {
        return json.readTree(mvc.perform(get(url).header("Authorization", adminToken()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private String adminToken() {
        return "Bearer " + jwt.generateToken(admin, admin + "@example.com", admin, Set.of("ADMIN"));
    }

    private static long idOf(JsonNode array, String field, String value) {
        for (JsonNode node : array) {
            if (value.equals(node.get(field).asText())) {
                return node.get("id").asLong();
            }
        }
        throw new AssertionError(value + " not found in " + array);
    }
}
