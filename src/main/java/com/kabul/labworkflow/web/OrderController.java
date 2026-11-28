package com.kabul.labworkflow.web;

import com.kabul.labworkflow.domain.Specimen;
import com.kabul.labworkflow.service.OrderService;
import com.kabul.labworkflow.web.dto.PlaceOrderRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Secure REST resource for order intake (REQ-4.2.1). */
@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @PostMapping
    public ResponseEntity<Specimen> placeOrder(@Valid @RequestBody PlaceOrderRequest request) {
        Specimen specimen = orderService.placeOrder(
                request.patientReference(), request.orderingClinician(), request.testCode(),
                request.patientUsername());
        return ResponseEntity.status(HttpStatus.CREATED).body(specimen);
    }
}
