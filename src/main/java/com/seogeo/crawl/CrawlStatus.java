package com.seogeo.crawl;

public enum CrawlStatus {
    QUEUED, RUNNING, COMPLETED, FAILED;

    public boolean isActive() {
        return this == QUEUED || this == RUNNING;
    }
}
