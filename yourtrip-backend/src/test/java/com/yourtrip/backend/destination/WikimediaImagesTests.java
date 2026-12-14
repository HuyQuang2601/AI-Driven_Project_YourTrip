package com.yourtrip.backend.destination;

import java.io.IOException;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

class WikimediaImagesTests {
    private final ObjectMapper json = new ObjectMapper();
    private static final String PHOTO = """
        {"query":{"pages":{"17":{"imageinfo":[{
          "thumburl":"https://thumb.wikimedia.org/place.jpg",
          "extmetadata":{"Artist":{"value":"<a>Ảnh &amp; Du lịch</a>"},
          "LicenseShortName":{"value":"CC BY 4.0"},
          "LicenseUrl":{"value":"https://creativecommons.org/licenses/by/4.0/"}}}]}}}}
        """;

    @Test void followsPreferredEntityWithoutNameSearch() throws Exception {
        var urls = new ArrayList<String>();
        var resolver = new WikimediaImages(url -> {
            urls.add(url);
            if (url.contains("wikidata.org")) return json.readTree("""
                {"entities":{"Q12":{"claims":{"P18":[{"rank":"deprecated","mainsnak":{"datavalue":{"value":"old.jpg"}}},
                {"mainsnak":{"datavalue":{"value":"Cầu Rồng.jpg"}}}]}}}}
                """);
            return json.readTree(PHOTO);
        });
        var image = resolver.resolve(json.createObjectNode().put("wikidata","Q12")).orElseThrow();
        assertEquals(2,urls.size());
        assertTrue(urls.get(1).contains("C%E1%BA%A7u%20R%E1%BB%93ng.jpg"));
        assertEquals("Ảnh & Du lịch",image.credit());
        assertEquals("CC BY 4.0",image.license());
        assertEquals("Cầu Rồng.jpg",image.title());
    }

    @Test void fallsBackToWikipediaAndRequiresAttribution() throws Exception {
        var refs = json.createObjectNode().put("wikidata","Q12").put("wikipedia","vi:Ngũ Hành Sơn");
        for (boolean credited : new boolean[]{true,false}) {
            var resolver = new WikimediaImages(url -> {
                if (url.contains("wikidata.org")) throw new IOException();
                if (url.startsWith("https://vi.wikipedia.org/")) return json.readTree("""
                    {"query":{"pages":{"2":{"pageimage":"Place.jpg"}}}}
                    """);
                return json.readTree(credited ? PHOTO : PHOTO.replace("Artist","Missing"));
            });
            assertEquals(credited,resolver.resolve(refs).isPresent());
        }
        assertTrue(new WikimediaImages(url -> {throw new AssertionError();})
            .resolve(json.createObjectNode().put("wikipedia","fake.org:Page")).isEmpty());
    }
}
