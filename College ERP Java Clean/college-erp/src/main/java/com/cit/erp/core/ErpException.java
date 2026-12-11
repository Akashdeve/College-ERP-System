package com.cit.erp.core;

/**
 * An error whose message is safe to show to the person using the ERP
 * (for example "Register number is required"). The web layer turns it into
 * a {@code {"success": false, "error": "..."}} response.
 */
public class ErpException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public ErpException(String message) {
        super(message);
    }

    public ErpException(String message, Throwable cause) {
        super(message, cause);
    }
}
