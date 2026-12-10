package com.mindcanvas.util;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

public final class Timestamps {

    private Timestamps() {
    }

    /** Server time truncated to the precision stored by MySQL DATETIME. */
    public static LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
    }
}
