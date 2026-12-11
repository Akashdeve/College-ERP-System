package com.cit.erp.web;

import com.cit.erp.core.ErpException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Turns errors into {"success": false, "error": "..."} so the screens can show the message. */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(ErpException.class)
    public ResponseEntity<Map<String, Object>> erp(ErpException e) {
        return body(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> other(Exception e) {
        e.printStackTrace();
        return body(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong: " + e.getMessage());
    }

    private static ResponseEntity<Map<String, Object>> body(HttpStatus status, String message) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("success", false);
        out.put("error", message == null ? "Unknown error" : message);
        return ResponseEntity.status(status).body(out);
    }
}
