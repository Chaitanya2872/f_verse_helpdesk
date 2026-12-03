package com.erp.ticketing.ticket.service;

import com.erp.ticketing.common.BadRequestException;
import com.erp.ticketing.common.NotFoundException;
import com.erp.ticketing.security.ErpUserPrincipal;
import com.erp.ticketing.ticket.dto.TicketRelationsDto.Link;
import com.erp.ticketing.ticket.dto.TicketRelationsDto.LinkRequest;
import com.erp.ticketing.ticket.dto.TicketRelationsDto.Watcher;
import com.erp.ticketing.ticket.model.Confidentiality;
import com.erp.ticketing.ticket.model.Ticket;
import com.erp.ticketing.ticket.model.TicketLink;
import com.erp.ticketing.ticket.model.TicketWatcher;
import com.erp.ticketing.ticket.repository.TicketLinkRepository;
import com.erp.ticketing.ticket.repository.TicketRepository;
import com.erp.ticketing.ticket.repository.TicketWatcherRepository;
import com.erp.ticketing.user.model.User;
import com.erp.ticketing.user.repository.UserRepository;
import com.erp.ticketing.user.service.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Watchers of a ticket and links between tickets (guide sections 11 and 13).
 *
 * <p>Watchers: anyone who can see a ticket may watch it; staff may add or remove other people. A watcher can then see
 * a STANDARD ticket (see {@link TicketAccessService}) and is emailed when it is resolved. Restricted and confidential
 * tickets only take watchers who can already see them, so watching never widens access to sensitive tickets.
 *
 * <p>Links: staff link two tickets they can both see. A link to a ticket the viewer cannot see is left out of the
 * list rather than revealed.
 */
@Service
public class TicketRelationsService {

    private final TicketRepository tickets;
    private final TicketWatcherRepository watchers;
    private final TicketLinkRepository links;
    private final UserRepository users;
    private final UserService userService;
    private final TicketAccessService access;
    private final ActivityLogService activity;

    public TicketRelationsService(TicketRepository tickets, TicketWatcherRepository watchers, TicketLinkRepository links,
                                  UserRepository users, UserService userService, TicketAccessService access,
                                  ActivityLogService activity) {
        this.tickets = tickets;
        this.watchers = watchers;
        this.links = links;
        this.users = users;
        this.userService = userService;
        this.access = access;
        this.activity = activity;
    }

    // ------------------------------------------------------------------ watchers

    @Transactional(readOnly = true)
    public List<Watcher> watchers(Long ticketId, ErpUserPrincipal principal) {
        User me = userService.getOrCreateCurrentUser(principal);
        visibleTicket(ticketId, principal, me);
        List<TicketWatcher> rows = watchers.findByTicketIdOrderByCreatedAtAsc(ticketId);
        Map<Long, User> byId = users.findAllById(rows.stream().map(TicketWatcher::getUserId).toList()).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return rows.stream()
                .map(w -> new Watcher(w.getUserId(), nameOf(byId.get(w.getUserId())), w.getUserId().equals(me.getId()),
                        w.getCreatedAt()))
                .toList();
    }

    /** {@code userId} null means the caller. Adding someone already watching is a no-op. */
    @Transactional
    public List<Watcher> addWatcher(Long ticketId, Long userId, ErpUserPrincipal principal) {
        User me = userService.getOrCreateCurrentUser(principal);
        Ticket ticket = visibleTicket(ticketId, principal, me);
        User target = userId == null || userId.equals(me.getId()) ? me : userService.getRequiredUser(userId);
        boolean self = target.getId().equals(me.getId());
        if (!self) {
            if (access.isRequesterOnly(principal)) {
                throw new BadRequestException("Only staff can add other people as watchers");
            }
            if (ticket.getConfidentiality() != Confidentiality.STANDARD && !alreadySees(ticket, target)) {
                throw new BadRequestException("This ticket is " + ticket.getConfidentiality().name().toLowerCase(Locale.ROOT)
                        + ": grant access first, then add the watcher");
            }
            if (!target.isActive()) {
                throw new BadRequestException(nameOf(target) + "'s account is inactive");
            }
        }
        if (!watchers.existsByTicketIdAndUserId(ticketId, target.getId())) {
            watchers.save(new TicketWatcher(ticketId, target.getId(), me.getId()));
            activity.logFieldChanged(ticket, me, "watcher", null, nameOf(target) + " is watching");
        }
        return watchers(ticketId, principal);
    }

    /** Anyone may stop watching; staff may remove other watchers. */
    @Transactional
    public List<Watcher> removeWatcher(Long ticketId, Long userId, ErpUserPrincipal principal) {
        User me = userService.getOrCreateCurrentUser(principal);
        Ticket ticket = visibleTicket(ticketId, principal, me);
        if (!userId.equals(me.getId()) && access.isRequesterOnly(principal)) {
            throw new BadRequestException("Only staff can remove other watchers");
        }
        watchers.findByTicketIdAndUserId(ticketId, userId).ifPresent(w -> {
            watchers.delete(w);
            watchers.flush();
            activity.logFieldChanged(ticket, me, "watcher", nameOf(users.findById(userId).orElse(null)) + " was watching", null);
        });
        // Someone who could see the ticket only as a watcher no longer can.
        return access.canView(ticket, principal, me) ? watchers(ticketId, principal) : List.of();
    }

    private boolean alreadySees(Ticket ticket, User user) {
        boolean party = ticket.getRequester().getId().equals(user.getId())
                || (ticket.getCreator() != null && ticket.getCreator().getId().equals(user.getId()))
                || (ticket.getAssignee() != null && ticket.getAssignee().getId().equals(user.getId()));
        return party || access.hasActiveGrant(ticket, user);
    }

    // ------------------------------------------------------------------ links

    @Transactional(readOnly = true)
    public List<Link> links(Long ticketId, ErpUserPrincipal principal) {
        User me = userService.getOrCreateCurrentUser(principal);
        visibleTicket(ticketId, principal, me);
        List<Link> out = new ArrayList<>();
        for (TicketLink link : links.findInvolving(ticketId)) {
            boolean outgoing = link.getTicketId().equals(ticketId);
            Long otherId = outgoing ? link.getRelatedTicketId() : link.getTicketId();
            Ticket other = tickets.findById(otherId).orElse(null);
            if (other == null || !access.canView(other, principal, me)) {
                continue;
            }
            out.add(new Link(link.getId(), label(link.getRelationType(), outgoing), other.getId(), other.getTicketNumber(),
                    other.getTitle(), other.getStatus().name(), link.getCreatedAt()));
        }
        return out;
    }

    @Transactional
    public List<Link> addLink(Long ticketId, LinkRequest request, ErpUserPrincipal principal) {
        User me = userService.getOrCreateCurrentUser(principal);
        if (access.isRequesterOnly(principal)) {
            throw new BadRequestException("Only staff can link tickets");
        }
        Ticket ticket = visibleTicket(ticketId, principal, me);
        Ticket other = resolveOther(request, principal, me);
        if (other.getId().equals(ticket.getId())) {
            throw new BadRequestException("A ticket cannot be linked to itself");
        }
        String relation = request.relation() == null ? "" : request.relation().trim().toUpperCase(Locale.ROOT);
        // Stored one way round: the inverse labels swap the two tickets.
        Ticket from;
        Ticket to;
        TicketLink.Type type;
        switch (relation) {
            case "RELATES_TO" -> { from = ticket; to = other; type = TicketLink.Type.RELATES_TO; }
            case "DUPLICATE_OF" -> { from = ticket; to = other; type = TicketLink.Type.DUPLICATE_OF; }
            case "DUPLICATED_BY" -> { from = other; to = ticket; type = TicketLink.Type.DUPLICATE_OF; }
            case "BLOCKS" -> { from = ticket; to = other; type = TicketLink.Type.BLOCKS; }
            case "BLOCKED_BY" -> { from = other; to = ticket; type = TicketLink.Type.BLOCKS; }
            default -> throw new BadRequestException(
                    "relation must be RELATES_TO, DUPLICATE_OF, DUPLICATED_BY, BLOCKS or BLOCKED_BY");
        }
        boolean exists = links.existsByTicketIdAndRelatedTicketIdAndRelationType(from.getId(), to.getId(), type)
                // The reverse direction would contradict it (A blocks B and B blocks A), or repeat it for RELATES_TO.
                || links.existsByTicketIdAndRelatedTicketIdAndRelationType(to.getId(), from.getId(), type);
        if (exists) {
            throw new BadRequestException("These tickets are already linked that way");
        }
        TicketLink link = new TicketLink();
        link.setTicketId(from.getId());
        link.setRelatedTicketId(to.getId());
        link.setRelationType(type);
        link.setCreatedBy(me.getId());
        links.save(link);
        activity.logFieldChanged(from, me, "link", null, label(type, true) + " " + to.getTicketNumber());
        activity.logFieldChanged(to, me, "link", null, label(type, false) + " " + from.getTicketNumber());
        return links(ticketId, principal);
    }

    @Transactional
    public List<Link> removeLink(Long ticketId, Long linkId, ErpUserPrincipal principal) {
        User me = userService.getOrCreateCurrentUser(principal);
        if (access.isRequesterOnly(principal)) {
            throw new BadRequestException("Only staff can unlink tickets");
        }
        Ticket ticket = visibleTicket(ticketId, principal, me);
        TicketLink link = links.findById(linkId)
                .filter(l -> l.getTicketId().equals(ticketId) || l.getRelatedTicketId().equals(ticketId))
                .orElseThrow(() -> new NotFoundException("Link not found: " + linkId));
        boolean outgoing = link.getTicketId().equals(ticketId);
        Ticket other = tickets.findById(outgoing ? link.getRelatedTicketId() : link.getTicketId()).orElse(null);
        links.delete(link);
        String otherNumber = other != null ? other.getTicketNumber() : "#" + link.getRelatedTicketId();
        activity.logFieldChanged(ticket, me, "link", label(link.getRelationType(), outgoing) + " " + otherNumber, null);
        if (other != null) {
            activity.logFieldChanged(other, me, "link", label(link.getRelationType(), !outgoing) + " "
                    + ticket.getTicketNumber(), null);
        }
        return links(ticketId, principal);
    }

    /** RELATES_TO reads the same both ways; the others have an inverse. */
    static String label(TicketLink.Type type, boolean outgoing) {
        return switch (type) {
            case RELATES_TO -> "RELATES_TO";
            case DUPLICATE_OF -> outgoing ? "DUPLICATE_OF" : "DUPLICATED_BY";
            case BLOCKS -> outgoing ? "BLOCKS" : "BLOCKED_BY";
        };
    }

    private Ticket resolveOther(LinkRequest request, ErpUserPrincipal principal, User me) {
        Ticket other;
        if (request.relatedTicketId() != null) {
            other = tickets.findById(request.relatedTicketId()).orElse(null);
        } else if (request.relatedTicketNumber() != null && !request.relatedTicketNumber().isBlank()) {
            other = tickets.findByTicketNumberIgnoreCase(request.relatedTicketNumber().trim()).orElse(null);
        } else {
            throw new BadRequestException("Give the other ticket's number or id");
        }
        // Not found and not visible look the same, so a guessed number reveals nothing.
        if (other == null || !access.canView(other, principal, me)) {
            throw new NotFoundException("Ticket not found");
        }
        return other;
    }

    // ------------------------------------------------------------------ helpers

    private Ticket visibleTicket(Long ticketId, ErpUserPrincipal principal, User me) {
        Ticket ticket = tickets.findById(ticketId).orElseThrow(() -> new NotFoundException("Ticket not found: " + ticketId));
        access.assertVisible(ticket, principal, me);
        return ticket;
    }

    private static String nameOf(User user) {
        if (user == null) {
            return "Someone";
        }
        return user.getName() != null && !user.getName().isBlank() ? user.getName() : "User #" + user.getId();
    }
}
