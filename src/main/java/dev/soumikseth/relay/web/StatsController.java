package dev.soumikseth.relay.web;

import dev.soumikseth.relay.service.StatsService;
import dev.soumikseth.relay.web.dto.StatsResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/stats")
public class StatsController {

    private final StatsService stats;

    public StatsController(StatsService stats) {
        this.stats = stats;
    }

    @GetMapping
    public StatsResponse stats() {
        return stats.stats();
    }
}
