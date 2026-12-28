package com.yourtrip.backend.destination.pricing;

import java.time.LocalDate;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

class TicketCatalogTests {
    private final ObjectMapper json = new ObjectMapper();

    @Test void loadsProductionFileAndRejectsUnverifiedBudgetAmounts() throws Exception {
        var catalog = new TicketCatalog(json,new ClassPathResource("place-enrichment.json"));
        assertNull(catalog.find(null));
        assertNull(catalog.find("Ngũ Hành Sơn"));
        assertNull(catalog.estimate("missing",false,0));
        assertEquals(100L,catalog.estimate("missing",true,100));

        String fixture = """
            [{"geoapifyPlaceId":"a","priceType":"FREE","amount":0,"currency":"VND","ticketLabel":"Entry",
              "sourceUrl":"https://example.org","checkedAt":"2026-01-01"},
             {"geoapifyPlaceId":"b","priceType":"FROM","amount":500,"currency":"VND","ticketLabel":"Entry",
              "sourceUrl":"https://example.org","checkedAt":"2026-01-01"}]
            """;
        var sample = new TicketCatalog(json,new ByteArrayResource(fixture.getBytes(StandardCharsets.UTF_8)));
        assertEquals(0L,sample.estimate("a",false,0));
        assertNull(sample.estimate("b",false,0));
        assertEquals(500L,sample.find("b").amount());
        assertFalse(sample.find("b").perPerson());
    }

    @Test void retainsVerifiedHistoryAndNeverBudgetsReferenceOrExtraFares() throws Exception {
        String fixture = """
            [{"geoapifyPlaceId":"a","priceType":"FIXED","amount":100,"currency":"VND","ticketLabel":"Older",
              "sourceUrl":"https://example.org","checkedAt":"2025-01-01","perPerson":true},
             {"geoapifyPlaceId":"a","priceType":"FIXED","amount":200,"currency":"VND","ticketLabel":"Entry",
              "sourceUrl":"https://example.org","checkedAt":"2026-01-01","effectiveFrom":"2026-01-01","effectiveTo":"2026-06-30","unit":"PERSON"},
             {"geoapifyPlaceId":"a","priceType":"UNKNOWN","currency":"VND","ticketLabel":"Lookup failed",
              "sourceUrl":"https://example.org","checkedAt":"2026-02-01"},
             {"geoapifyPlaceId":"a","priceType":"FIXED","amount":30,"currency":"VND","ticketLabel":"Lift",
              "sourceUrl":"https://example.org","checkedAt":"2026-03-01","fareCode":"LIFT","unit":"VISIT"},
             {"geoapifyPlaceId":"b","priceType":"FREE","amount":0,"currency":"VND","ticketLabel":"Legacy",
              "sourceUrl":"https://example.org"},
             {"geoapifyPlaceId":"c","priceType":"FREE","amount":0,"currency":"VND","ticketLabel":"Season",
              "sourceUrl":"https://example.org","checkedAt":"2026-01-01","tariffYear":2026}]
            """;
        var catalog = new TicketCatalog(json,new ByteArrayResource(fixture.getBytes(StandardCharsets.UTF_8)));
        var start = LocalDate.of(2026,1,1);
        var end = LocalDate.of(2026,6,30);
        assertEquals(100L,catalog.find("a",start.minusDays(1)).amount());
        assertEquals(400L,catalog.quote("a",false,0,2,start).cost());
        assertEquals(200L,catalog.quote("a",false,0,1,end).cost());
        assertEquals(30L,catalog.alternatives("a").get(0).amount());
        var stale = catalog.quote("a",true,200,1,end.plusDays(1));
        assertEquals(start,stale.price().checkedAt());
        assertEquals(TicketCatalog.PriceType.UNKNOWN,stale.priceType());
        assertNull(stale.minimumCost());
        assertNull(stale.cost());
        assertNull(catalog.find("b").checkedAt());
        assertNull(catalog.estimate("b",false,0));
        assertEquals(0L,catalog.quote("c",false,0,1,start).cost());
        assertNull(catalog.quote("c",false,0,1,start.plusYears(1)).cost());
        assertNull(catalog.quote("c",false,0,1,start.minusYears(1)).cost());
        assertTrue(json.writeValueAsString(catalog.find("b")).contains("UNDATED"));
    }
}
