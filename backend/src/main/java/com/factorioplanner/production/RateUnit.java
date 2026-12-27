package com.factorioplanner.production;

public enum RateUnit {
    PER_SECOND(1), PER_MINUTE(60);

    private final double perSecondDivisor;

    RateUnit(double perSecondDivisor) {
        this.perSecondDivisor = perSecondDivisor;
    }

    public double toPerSecond(double amount) {
        return amount / perSecondDivisor;
    }
}
