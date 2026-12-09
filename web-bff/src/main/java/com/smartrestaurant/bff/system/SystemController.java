package com.smartrestaurant.bff.system;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Dashboard data: health of every service and state of the Order Service circuit breakers, in one call. */
@RestController
public class SystemController {

    private final HealthAggregator healthAggregator;

    public SystemController(HealthAggregator healthAggregator) {
        this.healthAggregator = healthAggregator;
    }

    @GetMapping("/bff/v1/system")
    public HealthAggregator.SystemView system() {
        return healthAggregator.check();
    }
}
