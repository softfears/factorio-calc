package com.factorioplanner.world;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * @param executable     Factorio already installed on this computer; blank to find or download one
 * @param directory      where downloaded games are kept
 * @param watchedMinutes game time during which the factory is watched
 * @param timeLimit      real time after which the results gathered so far are used
 */
@ConfigurationProperties("planner.worlds")
record WorldProperties(String executable, String directory, int watchedMinutes, Duration timeLimit) {
}
