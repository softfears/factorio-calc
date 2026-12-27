package com.factorioplanner.logistics;

/** Planning throughput of one pipeline, with the reasoning and source shown to the user. */
public record Pipeline(double perSecond, String description, String source) {
}
