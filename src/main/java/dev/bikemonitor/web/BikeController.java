package dev.bikemonitor.web;

import dev.bikemonitor.alert.BikePageService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/** Data for the web page in frontend/. Read-only, and without a login: server.address keeps it on this computer. */
@RestController
@RequestMapping("/api/bikes")
class BikeController {

    private final BikePageService bikes;

    BikeController(BikePageService bikes) {
        this.bikes = bikes;
    }

    @GetMapping
    BikePageService.Overview all() {
        return bikes.overview(OffsetDateTime.now(ZoneOffset.UTC));
    }

    @GetMapping("/{id}")
    ResponseEntity<BikePageService.Card> one(@PathVariable long id) {
        return ResponseEntity.of(bikes.card(id, OffsetDateTime.now(ZoneOffset.UTC)));
    }
}
