package dev.bikemonitor.web;

import dev.bikemonitor.alert.BikeMarkRepository;
import dev.bikemonitor.alert.BikeMarkRepository.BikeMark;
import dev.bikemonitor.alert.BikeMarkRepository.Mark;
import dev.bikemonitor.alert.BikePageService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BikeController.class)
class BikeControllerTest {

    private static final BikeMark SAVED = new BikeMark(Mark.INTERESTING, null, OffsetDateTime.parse("2026-12-29T10:00:00Z"));

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private BikePageService bikes;
    @MockitoBean
    private BikeMarkRepository marks;
    @Value("${server.address}")
    private String address;

    @Test
    void writesDatesAsText() throws Exception {
        when(bikes.overview(any())).thenReturn(new BikePageService.Overview(OffsetDateTime.parse("2026-12-28T12:21:30Z"),
                new BigDecimal("800"), 180, List.of(), Map.of(7L, SAVED)));

        mvc.perform(get("/api/bikes")).andExpect(status().isOk())
                .andExpect(jsonPath("$.lastCrawl").value("2026-12-28T12:21:30Z"))
                .andExpect(jsonPath("$.maxPrice").value(800))
                .andExpect(jsonPath("$.bikes").isEmpty())
                .andExpect(jsonPath("$.marks.7.mark").value("INTERESTING"));
    }

    @Test
    void aBikeThatIsNotOnSaleIsNotFound() throws Exception {
        when(bikes.card(anyLong(), any())).thenReturn(Optional.empty());

        mvc.perform(get("/api/bikes/5")).andExpect(status().isNotFound());
    }

    @Test
    void savesTheMarkAndTheNote() throws Exception {
        when(marks.setMark(eq(7L), eq(Mark.INTERESTING), any())).thenReturn(Optional.of(SAVED));
        when(marks.setNote(eq(7L), eq("Skambinti šeštadienį"), any())).thenReturn(Optional.of(SAVED));

        mvc.perform(json("/api/bikes/7/mark", "{\"mark\":\"INTERESTING\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedAt").value("2026-12-29T10:00:00Z"));
        mvc.perform(json("/api/bikes/7/note", "{\"note\":\" Skambinti šeštadienį\\n\"}")).andExpect(status().isOk());
        mvc.perform(json("/api/bikes/7/mark", "{\"mark\":null}"));
        verify(marks).setMark(eq(7L), isNull(), any());
        mvc.perform(json("/api/bikes/7/note", "{\"note\":\"  \"}"));
        verify(marks).setNote(eq(7L), isNull(), any());
    }

    @Test
    void refusesWrongMarksAndUnknownBikes() throws Exception {
        when(marks.setMark(anyLong(), any(), any())).thenReturn(Optional.empty());

        mvc.perform(json("/api/bikes/8/mark", "{\"mark\":\"VIEWED\"}")).andExpect(status().isNotFound());
        mvc.perform(json("/api/bikes/7/mark", "{\"mark\":\"SOLD\"}")).andExpect(status().isBadRequest());
        mvc.perform(json("/api/bikes/7/note", "{\"note\":\"" + "a".repeat(BikeController.MAX_NOTE + 1) + "\"}"))
                .andExpect(status().isBadRequest());
        verify(marks, never()).setNote(anyLong(), any(), any());
    }

    /** A page of another site can send a form or plain text without asking, but for JSON the browser asks first. */
    @Test
    void anotherSiteCannotChangeAnything() throws Exception {
        mvc.perform(post("/api/bikes/7/mark")).andExpect(status().isMethodNotAllowed());
        mvc.perform(put("/api/bikes/7/mark").contentType(MediaType.TEXT_PLAIN).content("{\"mark\":\"VIEWED\"}"))
                .andExpect(status().isUnsupportedMediaType());
        mvc.perform(options("/api/bikes/7/mark").header("Origin", "https://example.com")
                .header("Access-Control-Request-Method", "PUT").header("Access-Control-Request-Headers", "content-type"))
                // without this header the browser does not send the change
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
        verifyNoInteractions(marks);
    }

    private static MockHttpServletRequestBuilder json(String path, String body) {
        return put(path).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    /** The page has no login, so other computers must not reach it. */
    @Test
    void onlyForThisComputer() {
        assertEquals("127.0.0.1", address);
    }
}
