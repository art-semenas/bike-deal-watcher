package dev.bikemonitor.eval.price;

import dev.bikemonitor.eval.prefilter.BuyerProperties;
import dev.bikemonitor.eval.prefilter.EvalRepository;
import dev.bikemonitor.eval.prefilter.PreFilter;
import org.springframework.stereotype.Component;

/** Reads the market from the database. It takes a second or two, so do it once per run and only when needed. */
@Component
public class MarketPrices {

    private final EvalRepository repository;
    private final PreFilter preFilter;
    private final BuyerProperties buyer;

    public MarketPrices(EvalRepository repository, PreFilter preFilter, BuyerProperties buyer) {
        this.repository = repository;
        this.preFilter = preFilter;
        this.buyer = buyer;
    }

    public Market load() {
        return new Market(repository.pricedListings(buyer.gravelCategories()), preFilter);
    }
}
