package com.yourtrip.backend.destination;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.ObjectMapper;

// Shared with Vite. Places are a curated snapshot of the Geoapify list, not details IDs.
public record DefaultRegion(String city, String center, double lon, double lat, int radius, List<Spot> places) {
    public record Spot(String id, String name, String address, List<String> categories) {}
    public static final DefaultRegion REGION = load();

    private static DefaultRegion load() {
        try (var input = new ClassPathResource("default-region.json").getInputStream()) {
            return new ObjectMapper().readValue(input, DefaultRegion.class);
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    public Map<String,Object> filter() {
        return Map.of("type","circle","lon",lon,"lat",lat,"radius",radius);
    }
}
