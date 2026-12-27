package com.factorioplanner.gamedata;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param directory optional folder with additional datasets, one subfolder each */
@ConfigurationProperties("planner.datasets")
public record DatasetProperties(String directory) {
}
