package com.seogeo.cms;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecretCipherTest {

    private final SecretCipher cipher = new SecretCipher(new CryptoProperties(
            Base64.getEncoder().encodeToString(new byte[32])));

    @Test
    void roundTripsWithRandomIv() {
        String a = cipher.encrypt("abcd efgh ijkl mnop");
        String b = cipher.encrypt("abcd efgh ijkl mnop");
        assertThat(a).startsWith("v1:").isNotEqualTo(b).doesNotContain("abcd");
        assertThat(cipher.decrypt(a)).isEqualTo("abcd efgh ijkl mnop");
    }

    @Test
    void detectsTampering() {
        String enc = cipher.encrypt("secret");
        byte[] raw = Base64.getDecoder().decode(enc.substring(3));
        raw[raw.length - 1] ^= 1;
        assertThatThrownBy(() -> cipher.decrypt("v1:" + Base64.getEncoder().encodeToString(raw)))
                .hasMessageContaining("tampered");
    }

    @Test
    void rejectsWrongKeyLength() {
        assertThatThrownBy(() -> new SecretCipher(new CryptoProperties(Base64.getEncoder().encodeToString(new byte[16]))))
                .isInstanceOf(IllegalStateException.class);
    }
}
