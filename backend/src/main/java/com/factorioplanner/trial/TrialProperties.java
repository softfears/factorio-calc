package com.factorioplanner.trial;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * @param gameMinutes the longest game time that a factory gets to reach its plan
 * @param timeLimit   real time after which the results gathered so far are used
 */
@ConfigurationProperties("planner.trials")
record TrialProperties(int gameMinutes, Duration timeLimit) {
}
