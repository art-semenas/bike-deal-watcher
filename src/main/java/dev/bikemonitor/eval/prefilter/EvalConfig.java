package dev.bikemonitor.eval.prefilter;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EvalConfig {

    @Bean
    public PreFilter preFilter(BuyerProperties buyer) {
        return new PreFilter(buyer.toProfile());
    }
}
