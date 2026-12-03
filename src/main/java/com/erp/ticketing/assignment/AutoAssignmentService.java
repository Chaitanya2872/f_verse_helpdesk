package com.erp.ticketing.assignment;

import com.erp.ticketing.department.model.Department;
import com.erp.ticketing.department.model.DepartmentMember;
import com.erp.ticketing.department.repository.DepartmentMemberRepository;
import com.erp.ticketing.department.repository.DepartmentRepository;
import com.erp.ticketing.sla.job.SlaMonitoringJob;
import com.erp.ticketing.ticket.repository.TicketRepository;
import com.erp.ticketing.user.model.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Picks a handler for a new ticket that routing left unassigned, by the department's assignment mode
 * (guide section 8). MANUAL picks nobody, so the ticket waits in the department queue.
 *
 * <p>Candidates are the department's active members, in user-id order; with the directory synced, only admins
 * handle tickets (the same rule as manual assignment). ROUND_ROBIN takes the next candidate after the one who got
 * the last automatic ticket. LEAST_LOADED takes the candidate with the fewest open tickets, breaking ties in
 * round-robin order so equal loads still rotate. The department row is locked while choosing, so two tickets
 * created at the same moment take consecutive turns rather than the same one.
 */
@Service
public class AutoAssignmentService {

    private final DepartmentRepository departments;
    private final DepartmentMemberRepository members;
    private final TicketRepository tickets;

    @Value("${app.directory-sync.enabled:false}")
    private boolean directorySyncEnabled;

    public AutoAssignmentService(DepartmentRepository departments, DepartmentMemberRepository members,
                                 TicketRepository tickets) {
        this.departments = departments;
        this.members = members;
        this.tickets = tickets;
    }

    /** Must run inside the ticket's transaction: it records the turn on the department. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<User> pick(Department department) {
        if (department == null || department.getAssignmentMode() == Department.AssignmentMode.MANUAL) {
            return Optional.empty();
        }
        Department locked = departments.findForAssignment(department.getId()).orElse(department);
        List<User> candidates = candidates(locked.getId());
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        List<User> rotation = rotation(candidates, locked.getLastAutoAssigneeId());
        User chosen = locked.getAssignmentMode() == Department.AssignmentMode.LEAST_LOADED
                ? leastLoaded(rotation)
                : rotation.get(0);
        locked.setLastAutoAssigneeId(chosen.getId());
        departments.save(locked);
        return Optional.of(chosen);
    }

    private List<User> candidates(Long departmentId) {
        return members.findByDepartment_Id(departmentId).stream()
                .map(DepartmentMember::getUser)
                .filter(User::isActive)
                .filter(u -> !directorySyncEnabled || u.getRoles().stream().anyMatch(r -> "ADMIN".equals(r.getName())))
                .sorted(Comparator.comparing(User::getId))
                .toList();
    }

    /** Candidates starting with the one after {@code lastId} (or the first, when there is no last). */
    static List<User> rotation(List<User> candidates, Long lastId) {
        // The first candidate with a higher id than the last one served; none (end of the list) wraps to the start.
        int start = 0;
        if (lastId != null) {
            for (int i = 0; i < candidates.size(); i++) {
                if (candidates.get(i).getId() > lastId) {
                    start = i;
                    break;
                }
            }
        }
        List<User> ordered = new ArrayList<>(candidates.subList(start, candidates.size()));
        ordered.addAll(candidates.subList(0, start));
        return ordered;
    }

    private User leastLoaded(List<User> rotation) {
        Map<Long, Long> open = new HashMap<>();
        for (Object[] row : tickets.countOpenByAssignee(rotation.stream().map(User::getId).toList(),
                SlaMonitoringJob.TERMINAL_STATUSES)) {
            open.put((Long) row[0], (Long) row[1]);
        }
        User best = rotation.get(0);
        long bestLoad = open.getOrDefault(best.getId(), 0L);
        for (User u : rotation) {
            long load = open.getOrDefault(u.getId(), 0L);
            if (load < bestLoad) {
                best = u;
                bestLoad = load;
            }
        }
        return best;
    }
}
