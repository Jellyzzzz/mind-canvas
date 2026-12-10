package com.mindcanvas.exception;

/** Local file storage failed; this is a server-side error, not an input error. */
public class StorageException extends RuntimeException {

    public StorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
