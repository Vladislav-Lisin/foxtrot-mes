package com.foxtrot.messenger.services;

import java.util.Base64;

/** Проверка публичного ключа личности: несжатая точка P-256 (65 байт, первый байт 0x04). */
public final class IdentityKeys {

    private static final int POINT_LENGTH = 65;

    private IdentityKeys() {}

    public static String validate(String base64) {
        if (base64 == null || base64.isBlank()) {
            throw new IllegalArgumentException("Публичный ключ не указан.");
        }
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Публичный ключ должен быть в base64.");
        }
        if (raw.length != POINT_LENGTH || raw[0] != 0x04) {
            throw new IllegalArgumentException("Некорректный публичный ключ P-256.");
        }
        return base64.trim();
    }
}
