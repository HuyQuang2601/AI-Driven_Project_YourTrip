package com.yourtrip.backend.destination.pricing;

import com.yourtrip.backend.destination.geoapify.GeoapifyController;

import com.yourtrip.backend.destination.pricing.TicketCatalog.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class CostKindTests {
    private CostKind classify(String... categories) {
        return new GeoapifyController.Place("id","Example","Hà Nội",List.of(categories)).costKind();
    }

    @Test void usesFullCategoryList() {
        assertEquals(CostKind.DISH,classify("catering","catering.restaurant"));
        assertEquals(CostKind.ROOM,classify("accommodation","accommodation.hotel","internet_access"));
        assertEquals(CostKind.CINEMA,classify("entertainment","entertainment.cinema"));
        assertEquals(CostKind.ADMISSION,classify("building","building.tourism","entertainment","entertainment.museum"));
        assertEquals(CostKind.GENERAL,classify("catering.restaurant","accommodation.hotel"));
        assertEquals(CostKind.GENERAL,classify("building"));
    }

    private Ticket price(String kind,String unit,String extra) {
        return new ObjectMapper().readValue("""
            {"geoapifyPlaceId":"test","priceType":"FIXED","amount":100,"currency":"VND",
             "ticketLabel":"Test","sourceUrl":"https://example.org","checkedAt":"2026-01-01",
             "costKind":"%s","unit":"%s"%s}
            """.formatted(kind,unit,extra), Ticket.class);
    }

    @Test void independentQuantitiesAndIndicativePrices() {
        var date=LocalDate.of(2026,2,1);
        var all=new Quantities(9,3,2,4,5);
        var guests=new Quantities(9,null,null,null,null);
        var dish=price("DISH","DISH","");
        var room=price("ROOM","ROOM_NIGHT","");
        var cinema=price("CINEMA","TICKET","");
        assertEquals("TICKETS",TicketCatalog.calculate(cinema,false,0,guests,date).missingReason());
        assertEquals("ROOM_NIGHTS",TicketCatalog.calculate(room,false,0,guests,date).missingReason());
        assertEquals("DISHES",TicketCatalog.calculate(dish,false,0,guests,date).missingReason());
        for(var item:List.of(dish,room,cinema))
            assertNull(TicketCatalog.calculate(item,false,0,guests,date).minimumCost());
        assertEquals(300L,TicketCatalog.calculate(dish,false,0,all,date).cost());
        assertEquals(800L,TicketCatalog.calculate(room,false,0,all,date).cost());
        assertEquals(500L,TicketCatalog.calculate(cinema,false,0,all,date).cost());
        assertEquals(250L,TicketCatalog.calculate(room,true,250,all,date).cost());
        assertNull(TicketCatalog.calculate(room,false,0,new Quantities(1,null,2,null,null),date).cost());
        for(var item:List.of(price("DISH","DISH",",\"basis\":\"AVERAGE\""),
                price("DISH","DISH",",\"basis\":\"RANGE\",\"maxAmount\":200"),
                price("CINEMA","TICKET",",\"conditions\":\"Monday\"")))
            assertNull(TicketCatalog.calculate(item,false,0,all,date).minimumCost());
    }
}
