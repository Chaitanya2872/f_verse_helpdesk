package com.erp.ticketing.directory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Runs the sync at startup, nightly, and on an admin's request (/admin/** requires ADMIN). */
@RestController
@RequestMapping("/api/helpdesk/admin")
public class DirectorySyncRunner {

    private static final Logger log = LoggerFactory.getLogger(DirectorySyncRunner.class);

    private final IdentityDirectoryClient client;
    private final DirectorySyncService service;
    private final boolean enabled;

    public DirectorySyncRunner(IdentityDirectoryClient client, DirectorySyncService service,
                               @Value("${app.directory-sync.enabled:false}") boolean enabled) {
        this.client = client;
        this.service = service;
        this.enabled = enabled;
    }

    @PostMapping("/directory-sync")
    public synchronized DirectorySyncService.Result syncNow() {
        DirectorySyncService.Result result = service.apply(client.fetch());
        log.info("Directory sync finished: {}", result);
        return result;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        runIfEnabled();
    }

    @Scheduled(cron = "${app.directory-sync.cron:0 30 2 * * *}", zone = "${app.directory-sync.zone:Asia/Kolkata}")
    public void nightly() {
        runIfEnabled();
    }

    private void runIfEnabled() {
        if (!enabled) {
            return;
        }
        try {
            syncNow();
        } catch (RuntimeException ex) {
            // Never stops the service: tickets keep working on the last synced directory.
            log.warn("Directory sync failed: {}", ex.getMessage());
        }
    }
}
