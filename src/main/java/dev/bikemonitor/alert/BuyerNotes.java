package dev.bikemonitor.alert;

import dev.bikemonitor.alert.ReviewNotes.Note;
import dev.bikemonitor.eval.price.PriceComparison;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** What is unclear, what to check, and one text with all questions for the seller (null when there are none). */
record BuyerNotes(List<Note> unclear, List<Note> toCheck, String question) {

    /** price may be null. */
    static BuyerNotes of(AlertRepository.Candidate c, AlertRules.Decision decision, PriceComparison price,
                         int riderHeightCm, OffsetDateTime now) {
        // a match can still have a minor unknown (wheel size), which is not worth a question
        List<Note> unclear = decision.outcome() == AlertRules.Outcome.REVIEW
                ? ReviewNotes.unclear(decision.result(), riderHeightCm) : List.of();
        List<Note> toCheck = new ArrayList<>(ViewingNotes.of(c, decision.result(), now));
        if (price != null && PriceNote.suspiciouslyCheap(price)) {
            toCheck.add(new Note("цена намного ниже похожих: старый велосипед, скрытый дефект или обман", null));
        }
        String questions = Stream.concat(unclear.stream(), toCheck.stream()).map(Note::question)
                .filter(Objects::nonNull).collect(Collectors.joining(" "));
        return new BuyerNotes(unclear, toCheck, questions.isEmpty() ? null : "Sveiki! " + questions);
    }
}
