package com.yourtrip.backend.destination.pricing;

import java.util.*;

public enum CostKind {
    ADMISSION, DISH, ROOM, CINEMA, GENERAL;

    public static CostKind of(String category) {
        String c = category.toLowerCase(Locale.ROOT).strip();
        if (c.startsWith("catering.") || c.equals("catering") || c.equals("nhà hàng") || c.equals("quán ăn")) return DISH;
        if (c.startsWith("accommodation.") || c.equals("accommodation")
                || c.equals("khách sạn")) return ROOM;
        if (c.startsWith("entertainment.cinema") || c.equals("rạp phim") || c.equals("rạp chiếu phim")) return CINEMA;
        if (c.startsWith("entertainment.museum") || c.startsWith("tourism.attraction")
                || c.startsWith("tourism.sights") || c.startsWith("heritage")
                || c.equals("bảo tàng") || c.equals("di tích") || c.equals("tham quan")) return ADMISSION;
        return GENERAL;
    }

    // Keep the most informative category in the existing column, independently of verified prices.
    public static String representative(List<String> categories) {
        String best = null;
        for (String category : categories) {
            CostKind kind = of(category);
            if (kind == GENERAL) continue;
            if (best != null && of(best) != kind) return "Khác";
            if (best == null || category.length() > best.length()) best = category;
        }
        return best != null ? best : categories.isEmpty() ? "tourism" : categories.get(0);
    }
}
