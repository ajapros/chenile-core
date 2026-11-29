package org.chenile.http.test.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.chenile.base.response.GenericResponse;
import org.chenile.core.annotation.ChenileOperation;
import org.chenile.http.annotation.BodyTypeSelector;
import org.chenile.http.annotation.ChenileController;
import org.chenile.http.annotation.ChenileParamType;
import org.chenile.http.annotation.InterceptedBy;
import org.chenile.http.handler.ControllerSupport;
import org.chenile.http.test.polymorph.Shape;
import org.chenile.http.test.polymorph.TicketPayload;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Polymorphic operations used by the polymorphism Cucumber features. */
@RestController
@ChenileController(value = "polymorphService", serviceName = "polymorphService",
        description = "Polymorphism test service")
public class PolymorphController extends ControllerSupport {

    @PatchMapping("/polymorph/ticket/{id}/{eventId}")
    @BodyTypeSelector("ticketEventBodyTypeSelector")
    @InterceptedBy("variantRecorder")
    public ResponseEntity<GenericResponse<Map<String, Object>>> ticket(HttpServletRequest request,
            @PathVariable("id") String id, @PathVariable("eventId") String eventId,
            @ChenileParamType(TicketPayload.class) @RequestBody String payload) {
        return process(request, id, eventId, payload);
    }

    @PostMapping("/polymorph/shape")
    @BodyTypeSelector("subclassBodyTypeSelector")
    @InterceptedBy("variantRecorder")
    public ResponseEntity<GenericResponse<Map<String, Object>>> shape(HttpServletRequest request,
            @ChenileParamType(Shape.class) @RequestBody String shape) {
        return process(request, shape);
    }

    @GetMapping("/polymorph/plain/{id}")
    @ChenileOperation(contractName = "plainFetch", description = "Fetch a plain value")
    public ResponseEntity<GenericResponse<String>> plain(HttpServletRequest request, @PathVariable("id") String id) {
        return process(request, id);
    }

    @GetMapping("/polymorph/unnamed/{id}")
    public ResponseEntity<GenericResponse<String>> unnamed(HttpServletRequest request,
            @PathVariable("id") String id) {
        return process(request, id);
    }
}
