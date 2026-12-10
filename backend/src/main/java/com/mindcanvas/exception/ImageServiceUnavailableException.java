package com.mindcanvas.exception;

/** The image service is unreachable or returned an unexpected server error. */
public class ImageServiceUnavailableException extends RuntimeException {

    public ImageServiceUnavailableException(String message) {
        super(message);
    }

    public ImageServiceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
