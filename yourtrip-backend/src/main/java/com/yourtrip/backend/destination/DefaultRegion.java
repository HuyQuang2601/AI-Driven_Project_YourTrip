package com.yourtrip.backend.destination;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.ObjectMapper;

// Shared with Vite. Places are a curated snapshot of the Geoapify list, not details IDs.
public record DefaultRegion(String city, String center, double lon, double lat, int radius, List<Spot> places, Map<String,Group> groups) {
    public record Spot(String id, String name, String address, List<String> categories, double lon, double lat) {}
    public record Group(String label,List<String> categories) {}
    public static final DefaultRegion REGION = load();

    private static DefaultRegion load() {
        try (var input = new ClassPathResource("default-region.json").getInputStream()) {
            return new ObjectMapper().readValue(input, DefaultRegion.class);
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    public double meters(double longitude,double latitude) {
        if (!(Math.abs(longitude)<=180 && Math.abs(latitude)<=90)) return Double.POSITIVE_INFINITY;
        double dy=Math.sin(Math.toRadians(latitude-lat)/2);
        double dx=Math.sin(Math.toRadians(longitude-lon)/2);
        double h=dy*dy+Math.cos(Math.toRadians(lat))*Math.cos(Math.toRadians(latitude))*dx*dx;
        return 12742017.6*Math.asin(Math.sqrt(Math.min(1,h)));
    }

    public List<String> matching(List<String> categories) {
        return groups.entrySet().stream().filter(e->e.getValue().categories().stream()
                .anyMatch(key->categories.stream().anyMatch(c->c.equals(key)||c.startsWith(key+"."))))
                .map(Map.Entry::getKey).toList();
    }

    public Map<String,Object> filter() {
        return Map.of("type","circle","lon",lon,"lat",lat,"radius",radius);
    }
}
