package org.jeecg.modules.rehealth.insurance;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Periodic task that closes overdue {@code TEMPORARY} service assignments and
 * records {@code EXPIRE} entries in {@code rehealth_insurance_assignment_change_log}.
 */
@Component
@ConditionalOnProperty(name = "rehealth.software-db.enabled", havingValue = "true")
public class InsuranceAssignmentExpiryScheduler {
    private static final Logger log = LoggerFactory.getLogger(InsuranceAssignmentExpiryScheduler.class);

    private final InsuranceAssignmentService assignmentService;

    public InsuranceAssignmentExpiryScheduler(InsuranceAssignmentService assignmentService) {
        this.assignmentService = assignmentService;
    }

    @Scheduled(fixedDelayString = "${rehealth.insurance.assignment-expiry-poll-ms:300000}")
    public void expireOverdueTemporaryAssignments() {
        try {
            int expired = assignmentService.expireTemporaryAssignments(LocalDateTime.now());
            if (expired > 0) {
                log.info("Expired {} overdue temporary insurance assignment(s)", expired);
            }
        } catch (Exception e) {
            log.warn("Temporary insurance assignment expiry run failed: {}", e.getClass().getSimpleName());
        }
    }
}
