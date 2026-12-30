package com.factorioplanner.trial;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * @param gameMinutes the longest game time that a factory gets to reach its plan
 * @param timeLimit   real time after which the results gathered so far are used
 * @param repairAttempts how many blueprints a repair tries at most, with the first one
 */
@ConfigurationProperties("planner.trials")
record TrialProperties(int gameMinutes, Duration timeLimit, int repairAttempts) {
}
