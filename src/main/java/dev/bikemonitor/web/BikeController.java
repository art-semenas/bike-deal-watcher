package dev.bikemonitor.web;

import dev.bikemonitor.alert.BikeMarkRepository;
import dev.bikemonitor.alert.BikeMarkRepository.BikeMark;
import dev.bikemonitor.alert.BikeMarkRepository.Mark;
import dev.bikemonitor.alert.BikePageService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Data for the web page in frontend/. It has no login: server.address keeps it on this computer. Only the owner's marks
 * and notes can be changed, with a JSON body: a browser does not let another site send one here.
 */
@RestController
@RequestMapping("/api/bikes")
class BikeController {

    static final int MAX_NOTE = 5000;

    /** null takes the mark back. */
    record MarkBody(Mark mark) {
    }

    /** null or blank takes the note back. */
    record NoteBody(String note) {
    }

    private final BikePageService bikes;
    private final BikeMarkRepository marks;

    BikeController(BikePageService bikes, BikeMarkRepository marks) {
        this.bikes = bikes;
        this.marks = marks;
    }

    @GetMapping
    BikePageService.Overview all() {
        return bikes.overview(OffsetDateTime.now(ZoneOffset.UTC));
    }

    @GetMapping("/{id}")
    ResponseEntity<BikePageService.Card> one(@PathVariable long id) {
        return ResponseEntity.of(bikes.card(id, OffsetDateTime.now(ZoneOffset.UTC)));
    }

    @PutMapping(path = "/{id}/mark", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BikeMark> mark(@PathVariable long id, @RequestBody MarkBody body) {
        return ResponseEntity.of(marks.setMark(id, body.mark(), OffsetDateTime.now(ZoneOffset.UTC)));
    }

    @PutMapping(path = "/{id}/note", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BikeMark> note(@PathVariable long id, @RequestBody NoteBody body) {
        String note = body.note() == null || body.note().isBlank() ? null : body.note().strip();
        if (note != null && note.length() > MAX_NOTE) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.of(marks.setNote(id, note, OffsetDateTime.now(ZoneOffset.UTC)));
    }
}
