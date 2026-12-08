package com.seogeo.cms;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param key base64-encoded 32-byte AES key for secrets stored in the database */
@ConfigurationProperties("app.crypto")
public record CryptoProperties(String key) {
}
