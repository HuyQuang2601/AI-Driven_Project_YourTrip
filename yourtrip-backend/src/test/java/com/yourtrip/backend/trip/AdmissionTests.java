package com.yourtrip.backend.trip;

import com.yourtrip.backend.destination.pricing.TicketCatalog;
import java.math.BigInteger;
import java.time.LocalDate;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

class AdmissionTests {
    @Test void groupsOnlySharedAdmissionsAndKeepsExpenses() throws Exception {
        var file = new ClassPathResource("place-enrichment.json");
        var json = new ObjectMapper();
        var catalog = new TicketCatalog(json,file);
        var tickets = json.readValue(file.getContentAsByteArray(),TicketCatalog.Ticket[].class);
        var date = LocalDate.of(2026,12,14);
        var shared = Arrays.stream(tickets).filter(t -> "THUY_SON".equals(t.admissionGroup()))
                .map(t -> catalog.quote(t.geoapifyPlaceId(),false,0,2,date)).toList();
        assertEquals(2,shared.size());
        var sum = new Budget.Calculator();
        sum.activity(1,"A",shared.get(0));
        sum.activity(1,"B",shared.get(1));
        sum.expense(15000);
        assertEquals(BigInteger.valueOf(95000),sum.result(100000).confirmed());
        sum.activity(2,"B",shared.get(1));
        assertEquals(BigInteger.valueOf(175000),sum.result(100000).confirmed());
        var restricted = Arrays.stream(tickets).filter(t -> "INTERNATIONAL".equals(t.fareCode()))
                .findFirst().orElseThrow();
        var quote = catalog.quote(restricted.geoapifyPlaceId(),false,0,2,date);
        assertNull(quote.minimumCost());
        assertFalse(catalog.alternatives(restricted.geoapifyPlaceId()).isEmpty());
        sum.activity(2,"C",quote);
        assertEquals(1,sum.result(100000).missing().size());
        assertEquals(Budget.Status.OVER,sum.result(100000).status());
    }
}
