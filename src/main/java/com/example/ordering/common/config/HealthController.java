package com.example.ordering.common.config;

import com.example.ordering.common.response.HealthResponse;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    @GetMapping
    @Operation(summary = "Check backend health")
    public HealthResponse health() {
        return new HealthResponse("UP", "ordering-system-backend");
    }
}
