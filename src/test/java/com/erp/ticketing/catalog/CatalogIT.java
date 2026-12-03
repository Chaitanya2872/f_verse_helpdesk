package com.erp.ticketing.catalog;

import com.erp.ticketing.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The department-wise catalog (V26/V27) and its server-side rules, against the real Flyway-migrated database.
 * Each test rolls back.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CatalogIT {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private JwtService jwt;

    // ------------------------------------------------------------------ seeded catalog

    @Test
    void theGuidesDepartmentsAreSeededWithTheirTypesAndCategories() throws Exception {
        List<String> departments = names(read("/api/helpdesk/catalog/departments", requester()));
        assertThat(departments).contains("Software", "Sales", "CRM", "P2P", "Presales", "Finance & Accounts", "HR",
                "IT / Infrastructure", "Administration / Facilities");

        List<String> softwareTypes = names(read("/api/helpdesk/catalog/departments/" + department("Software")
                + "/ticket-types", requester()));
        assertThat(softwareTypes).containsSubsequence("Bug / Defect", "Development Request", "Technical Support",
                "Deployment", "Maintenance", "General Request");
        assertThat(softwareTypes).doesNotContain("Hardware");

        List<String> bugCategories = names(read("/api/helpdesk/catalog/ticket-types/" + type("Software", "Bug / Defect")
                + "/categories", requester()));
        assertThat(bugCategories).startsWith("UI Bug").contains("Production Bug").hasSize(7);
    }

    @Test
    void employeeRelationsTicketsAreRestrictedByDefault() throws Exception {
        long hr = department("HR");
        long relations = type("HR", "Employee Relations");
        long grievance = category(relations, "Grievance");

        JsonNode ticket = create(requester(), hr, relations, grievance, null).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString().transform(this::tree);

        assertThat(ticket.get("confidentiality").asText()).isEqualTo("RESTRICTED");
    }

    // ------------------------------------------------------------------ creating with a department

    @Test
    void aTicketRaisedWithADepartmentGoesToThatDepartment() throws Exception {
        long software = department("Software");
        long bug = type("Software", "Bug / Defect");
        long production = category(bug, "Production Bug");

        JsonNode ticket = tree(create(requester(), software, bug, production, null)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        assertThat(ticket.get("departmentName").asText()).isEqualTo("Software");
        assertThat(ticket.get("ticketNumber").asText()).startsWith("SW-");
        assertThat(ticket.get("categoryName").asText()).isEqualTo("Production Bug");
        assertThat(ticket.get("subcategoryId").isNull()).isTrue();
    }

    @Test
    void aTypeTheDepartmentDoesNotOfferIsRejected() throws Exception {
        long bug = type("Software", "Bug / Defect");
        create(requester(), department("HR"), bug, category(bug, "UI Bug"), null).andExpect(status().isBadRequest());
    }

    @Test
    void aCategoryOfAnotherTypeIsRejected() throws Exception {
        long bug = type("Software", "Bug / Defect");
        long deploymentCategory = category(type("Software", "Deployment"), "Rollback Request");
        create(requester(), department("Software"), bug, deploymentCategory, null).andExpect(status().isBadRequest());
    }

    @Test
    void aPreferredDueDateIsStoredButNotInThePast() throws Exception {
        long software = department("Software");
        long bug = type("Software", "Bug / Defect");
        long ui = category(bug, "UI Bug");
        String future = java.time.LocalDate.now().plusDays(10).toString();

        JsonNode ticket = tree(mvc.perform(post("/api/helpdesk/tickets").header("Authorization", bearer(requester(), "REQUESTER"))
                        .contentType("application/json")
                        .content("{\"departmentId\": " + software + ", \"typeId\": " + bug + ", \"categoryId\": " + ui
                                + ", \"title\": \"t\", \"description\": \"d\", \"priority\": \"P3\", \"preferredDueDate\": \""
                                + future + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(ticket.get("preferredDueDate").asText()).isEqualTo(future);

        mvc.perform(post("/api/helpdesk/tickets").header("Authorization", bearer(requester(), "REQUESTER"))
                        .contentType("application/json")
                        .content("{\"departmentId\": " + software + ", \"typeId\": " + bug + ", \"categoryId\": " + ui
                                + ", \"title\": \"t\", \"description\": \"d\", \"priority\": \"P3\", \"preferredDueDate\": \""
                                + java.time.LocalDate.now().minusDays(5) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ subcategories

    @Test
    void subcategoriesAreOfferedUnderTheirCategoryAndCheckedOnCreate() throws Exception {
        String admin = admin();
        long software = department("Software");
        long bug = type("Software", "Bug / Defect");
        long production = category(bug, "Production Bug");
        long uiBug = category(bug, "UI Bug");
        long checkout = createCategory(admin, bug, "Checkout failure", production).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString().transform(this::tree).get("id").asLong();

        assertThat(names(read("/api/helpdesk/catalog/categories/" + production + "/subcategories", requester())))
                .containsExactly("Checkout failure");
        assertThat(names(read("/api/helpdesk/catalog/ticket-types/" + bug + "/categories", requester())))
                .as("top level only").doesNotContain("Checkout failure");

        JsonNode ticket = tree(create(requester(), software, bug, production, checkout)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(ticket.get("subcategoryName").asText()).isEqualTo("Checkout failure");

        // A subcategory of another category, and a subcategory given as the category.
        create(requester(), software, bug, uiBug, checkout).andExpect(status().isBadRequest());
        create(requester(), software, bug, checkout, null).andExpect(status().isBadRequest());
    }

    @Test
    void subcategoriesGoOneLevelDeepAndNamesAreUniquePerLevel() throws Exception {
        String admin = admin();
        long bug = type("Software", "Bug / Defect");
        long production = category(bug, "Production Bug");
        long child = createCategory(admin, bug, "Child", production).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString().transform(this::tree).get("id").asLong();

        createCategory(admin, bug, "Grandchild", child).andExpect(status().isBadRequest());
        // Duplicate name at the same level (case-insensitive), and a parent of another type.
        createCategory(admin, bug, "production bug", null).andExpect(status().isBadRequest());
        createCategory(admin, type("Software", "Deployment"), "Child", production).andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ deactivation

    @Test
    void anInactiveCategoryIsHiddenAndRefusedButStaysOnOldTickets() throws Exception {
        String admin = admin();
        long software = department("Software");
        long bug = type("Software", "Bug / Defect");
        long perf = category(bug, "Performance Issue");
        long oldTicket = tree(create(requester(), software, bug, perf, null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();

        mvc.perform(put("/api/helpdesk/admin/categories/{id}", perf).header("Authorization", bearer(admin, "ADMIN"))
                .contentType("application/json").content("{\"active\": false}")).andExpect(status().isOk());

        assertThat(names(read("/api/helpdesk/catalog/ticket-types/" + bug + "/categories", requester())))
                .doesNotContain("Performance Issue");
        create(requester(), software, bug, perf, null).andExpect(status().isBadRequest());
        JsonNode old = tree(mvc.perform(get("/api/helpdesk/tickets/{id}", oldTicket).header("Authorization", bearer(admin, "ADMIN")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(old.get("categoryName").asText()).isEqualTo("Performance Issue");
    }

    @Test
    void anInactiveDepartmentIsHiddenAndRefused() throws Exception {
        String admin = admin();
        long presales = department("Presales");
        long demo = type("Presales", "Demo Request");

        mvc.perform(put("/api/helpdesk/departments/{id}", presales).header("Authorization", bearer(admin, "ADMIN"))
                .contentType("application/json").content("{\"active\": false}")).andExpect(status().isOk());

        assertThat(names(read("/api/helpdesk/catalog/departments", requester()))).doesNotContain("Presales");
        create(requester(), presales, demo, category(demo, "Product Demo"), null).andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ admin mapping

    @Test
    void anAdminSetsWhichTypesADepartmentOffers() throws Exception {
        String admin = admin();
        long hr = department("HR");
        long general = type("HR", "General Request");
        long attendance = type("HR", "Attendance");

        mvc.perform(put("/api/helpdesk/admin/departments/{id}/ticket-types", hr).header("Authorization", bearer(admin, "ADMIN"))
                        .contentType("application/json").content("{\"ticketTypeIds\": [" + general + ", " + attendance + "]}"))
                .andExpect(status().isOk());

        assertThat(names(read("/api/helpdesk/catalog/departments/" + hr + "/ticket-types", requester())))
                .containsExactly("General Request", "Attendance");
        long leave = category(type("Software", "Bug / Defect"), "UI Bug");
        create(requester(), hr, type("Software", "Bug / Defect"), leave, null).andExpect(status().isBadRequest());
    }

    @Test
    void onlyAdminsChangeTheMapping() throws Exception {
        mvc.perform(put("/api/helpdesk/admin/departments/{id}/ticket-types", department("HR"))
                        .header("Authorization", bearer(requester(), "REQUESTER"))
                        .contentType("application/json").content("{\"ticketTypeIds\": []}"))
                .andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ helpers

    private ResultActions create(String login, long departmentId, long typeId, long categoryId, Long subcategoryId)
            throws Exception {
        String body = "{\"departmentId\": " + departmentId + ", \"typeId\": " + typeId + ", \"categoryId\": " + categoryId
                + (subcategoryId != null ? ", \"subcategoryId\": " + subcategoryId : "")
                + ", \"title\": \"Catalog ticket\", \"description\": \"d\", \"priority\": \"P3\"}";
        return mvc.perform(post("/api/helpdesk/tickets").header("Authorization", bearer(login, "REQUESTER"))
                .contentType("application/json").content(body));
    }

    private ResultActions createCategory(String admin, long typeId, String name, Long parentId) throws Exception {
        String body = "{\"ticketTypeId\": " + typeId + ", \"name\": \"" + name + "\""
                + (parentId != null ? ", \"parentCategoryId\": " + parentId : "") + "}";
        return mvc.perform(post("/api/helpdesk/admin/categories").header("Authorization", bearer(admin, "ADMIN"))
                .contentType("application/json").content(body));
    }

    private long department(String name) throws Exception {
        return idOf(read("/api/helpdesk/departments", admin()), "departmentName", name);
    }

    private long type(String departmentName, String typeName) throws Exception {
        return idOf(read("/api/helpdesk/admin/departments/" + department(departmentName) + "/ticket-types", admin()),
                "name", typeName);
    }

    private long category(long typeId, String name) throws Exception {
        return idOf(read("/api/helpdesk/categories?typeId=" + typeId, admin()), "name", name);
    }

    private JsonNode read(String url, String login) throws Exception {
        String role = login.startsWith("admin") ? "ADMIN" : "REQUESTER";
        return tree(mvc.perform(get(url).header("Authorization", bearer(login, role)))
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

    private static List<String> names(JsonNode array) {
        List<String> names = new ArrayList<>();
        array.forEach(n -> names.add(n.get("name").asText()));
        return names;
    }

    private JsonNode tree(String body) {
        try {
            return json.readTree(body);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private String requester() {
        return "req-" + UUID.randomUUID();
    }

    private String admin() {
        return "admin-" + UUID.randomUUID();
    }

    private String bearer(String login, String role) {
        return "Bearer " + jwt.generateToken(login, login + "@example.com", login, Set.of(role));
    }
}
