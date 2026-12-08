package com.seogeo.audit;

public enum Severity {
    CRITICAL(30), HIGH(15), MEDIUM(7), LOW(3), INFO(0);

    /** Score points a category loses when the issue affects every page (or the whole site). */
    final int weight;

    Severity(int weight) {
        this.weight = weight;
    }
}
