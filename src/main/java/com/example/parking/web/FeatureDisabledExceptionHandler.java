package com.example.parking.web;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.view.RedirectView;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.FlashMapManager;
import org.springframework.web.servlet.support.RequestContextUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.Optional;

/**
 * Narrow, safe global handler that ONLY normalizes FeatureDisabledException.
 * - If the client wants JSON -> 409 Conflict with {"message": "..."}.
 * - Otherwise -> redirect back (or /) with a flash "err" message.
 *
 * This avoids 500s without touching existing controllers.
 */
@ControllerAdvice(annotations = Controller.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class FeatureDisabledExceptionHandler {

    @ExceptionHandler(FeatureDisabledException.class)
    public Object handle(FeatureDisabledException ex,
                         HttpServletRequest request,
                         HttpServletResponse response) {

        if (wantsJson(request)) {
            return ResponseEntity
                    .status(HttpStatus.CONFLICT)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("message", ex.getMessage()));
        }

        // HTML/browser: redirect back with flash error
        String referer = Optional.ofNullable(request.getHeader("Referer")).orElse("/");
        FlashMap flash = RequestContextUtils.getOutputFlashMap(request);
        if (flash != null) {
            flash.put("err", ex.getMessage());
            FlashMapManager mgr = RequestContextUtils.getFlashMapManager(request);
            if (mgr != null) {
                mgr.saveOutputFlashMap(flash, request, response);
            }
        }
        RedirectView rv = new RedirectView(referer);
        rv.setExposeModelAttributes(false);
        return rv;
    }

    private static boolean wantsJson(HttpServletRequest req) {
        String accept = Optional.ofNullable(req.getHeader("Accept")).orElse("");
        String contentType = Optional.ofNullable(req.getHeader("Content-Type")).orElse("");
        String xhr = Optional.ofNullable(req.getHeader("X-Requested-With")).orElse("");

        // Treat as JSON for typical AJAX/fetch/axios clients
        if (accept.contains("application/json")) return true;
        if (contentType.contains("application/json")) return true;
        if ("XMLHttpRequest".equalsIgnoreCase(xhr)) return true;

        // Fallback: if client only accepts anything, prefer HTML redirect.
        return false;
    }
}
