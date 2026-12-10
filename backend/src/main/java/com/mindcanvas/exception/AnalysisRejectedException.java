package com.mindcanvas.exception;

/** The image service rejected an image that passed basic upload validation. */
public class AnalysisRejectedException extends RuntimeException {

    public AnalysisRejectedException(String message) {
        super(message);
    }
}
