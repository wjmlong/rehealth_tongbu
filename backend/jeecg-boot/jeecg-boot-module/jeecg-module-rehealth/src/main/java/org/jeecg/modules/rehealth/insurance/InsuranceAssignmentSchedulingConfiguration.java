package org.jeecg.modules.rehealth.insurance;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables Spring scheduled tasks for insurance assignment maintenance when software_db is enabled.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "rehealth.software-db.enabled", havingValue = "true")
public class InsuranceAssignmentSchedulingConfiguration {
}
