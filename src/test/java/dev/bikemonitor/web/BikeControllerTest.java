package dev.bikemonitor.web;

import dev.bikemonitor.alert.BikePageService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BikeController.class)
class BikeControllerTest {

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private BikePageService bikes;
    @Value("${server.address}")
    private String address;

    @Test
    void writesDatesAsText() throws Exception {
        when(bikes.overview(any())).thenReturn(new BikePageService.Overview(OffsetDateTime.parse("2026-12-28T12:21:30Z"),
                new BigDecimal("800"), 180, List.of()));

        mvc.perform(get("/api/bikes")).andExpect(status().isOk())
                .andExpect(jsonPath("$.lastCrawl").value("2026-12-28T12:21:30Z"))
                .andExpect(jsonPath("$.maxPrice").value(800))
                .andExpect(jsonPath("$.bikes").isEmpty());
    }

    @Test
    void aBikeThatIsNotOnSaleIsNotFound() throws Exception {
        when(bikes.card(anyLong(), any())).thenReturn(Optional.empty());

        mvc.perform(get("/api/bikes/5")).andExpect(status().isNotFound());
    }

    @Test
    void readOnly() throws Exception {
        mvc.perform(post("/api/bikes")).andExpect(status().isMethodNotAllowed());
    }

    /** The page has no login, so other computers must not reach it. */
    @Test
    void onlyForThisComputer() {
        assertEquals("127.0.0.1", address);
    }
}
