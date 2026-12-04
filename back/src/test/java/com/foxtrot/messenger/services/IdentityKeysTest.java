package com.foxtrot.messenger.services;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IdentityKeysTest {

    private static String validKey() {
        byte[] point = new byte[65];
        point[0] = 0x04;
        return Base64.getEncoder().encodeToString(point);
    }

    @Test
    void acceptsUncompressedP256Point() {
        assertThat(IdentityKeys.validate(validKey())).isEqualTo(validKey());
    }

    @Test
    void rejectsWrongLengthOrFormat() {
        String short_ = Base64.getEncoder().encodeToString(new byte[32]);
        assertThatThrownBy(() -> IdentityKeys.validate(short_)).isInstanceOf(IllegalArgumentException.class);

        byte[] compressedPrefix = new byte[65];
        compressedPrefix[0] = 0x02;
        String wrongPrefix = Base64.getEncoder().encodeToString(compressedPrefix);
        assertThatThrownBy(() -> IdentityKeys.validate(wrongPrefix)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsEmptyAndNotBase64() {
        assertThatThrownBy(() -> IdentityKeys.validate(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> IdentityKeys.validate("не base64!")).isInstanceOf(IllegalArgumentException.class);
    }
}
