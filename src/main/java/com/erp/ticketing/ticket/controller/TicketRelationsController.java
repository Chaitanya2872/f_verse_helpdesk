package com.erp.ticketing.ticket.controller;

import com.erp.ticketing.security.ErpUserPrincipal;
import com.erp.ticketing.ticket.dto.TicketRelationsDto.Link;
import com.erp.ticketing.ticket.dto.TicketRelationsDto.LinkRequest;
import com.erp.ticketing.ticket.dto.TicketRelationsDto.WatchRequest;
import com.erp.ticketing.ticket.dto.TicketRelationsDto.Watcher;
import com.erp.ticketing.ticket.service.TicketRelationsService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Watchers of a ticket and its links to other tickets. Every call checks the caller can see the ticket. */
@RestController
@RequestMapping("/api/helpdesk/tickets/{ticketId}")
public class TicketRelationsController {

    private final TicketRelationsService relations;

    public TicketRelationsController(TicketRelationsService relations) {
        this.relations = relations;
    }

    @GetMapping("/watchers")
    public List<Watcher> watchers(@PathVariable Long ticketId, @AuthenticationPrincipal ErpUserPrincipal principal) {
        return relations.watchers(ticketId, principal);
    }

    /** Body optional: without a userId the caller watches the ticket. */
    @PostMapping("/watchers")
    public List<Watcher> addWatcher(@PathVariable Long ticketId, @RequestBody(required = false) WatchRequest request,
                                    @AuthenticationPrincipal ErpUserPrincipal principal) {
        return relations.addWatcher(ticketId, request == null ? null : request.userId(), principal);
    }

    @DeleteMapping("/watchers/{userId}")
    public List<Watcher> removeWatcher(@PathVariable Long ticketId, @PathVariable Long userId,
                                       @AuthenticationPrincipal ErpUserPrincipal principal) {
        return relations.removeWatcher(ticketId, userId, principal);
    }

    @GetMapping("/links")
    public List<Link> links(@PathVariable Long ticketId, @AuthenticationPrincipal ErpUserPrincipal principal) {
        return relations.links(ticketId, principal);
    }

    @PostMapping("/links")
    public List<Link> addLink(@PathVariable Long ticketId, @RequestBody LinkRequest request,
                              @AuthenticationPrincipal ErpUserPrincipal principal) {
        return relations.addLink(ticketId, request, principal);
    }

    @DeleteMapping("/links/{linkId}")
    public List<Link> removeLink(@PathVariable Long ticketId, @PathVariable Long linkId,
                                 @AuthenticationPrincipal ErpUserPrincipal principal) {
        return relations.removeLink(ticketId, linkId, principal);
    }
}
