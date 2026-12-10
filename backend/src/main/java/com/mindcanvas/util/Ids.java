package com.mindcanvas.util;

import com.mindcanvas.exception.InvalidRequestException;
import java.util.UUID;

public final class Ids {

    private Ids() {
    }

    /** Parses a path/query UUID and normalizes it to the stored lowercase form. */
    public static String requireUuid(String raw, String label) {
        if (raw == null || raw.isBlank()) {
            throw new InvalidRequestException(label + " 不能为空");
        }
        try {
            return UUID.fromString(raw).toString();
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(label + " 不是合法的 UUID");
        }
    }
}
