package com.seogeo.crawl;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HostGuardTest {

    @Test
    void blocksPrivateAddressesUnlessTheHostIsAllowlisted() {
        HostGuard guard = new HostGuard(false, List.of("localhost"));
        assertThatCode(() -> guard.check(URI.create("http://localhost/"))).doesNotThrowAnyException();
        assertThatThrownBy(() -> guard.check(URI.create("http://127.0.0.1/")))
                .hasMessageContaining("private address");
        assertThatThrownBy(() -> guard.check(URI.create("http://169.254.169.254/latest/meta-data")))
                .hasMessageContaining("private address");
    }
}
