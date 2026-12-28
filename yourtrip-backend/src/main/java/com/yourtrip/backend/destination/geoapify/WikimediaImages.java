package com.yourtrip.backend.destination.geoapify;

import com.yourtrip.backend.destination.pricing.TicketCatalog;

import com.yourtrip.backend.destination.geoapify.GeoapifyController.Media;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import org.springframework.web.util.HtmlUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

final class WikimediaImages {
    // Reviewed Commons thumbnails in public/images. Match the original Places ID only.
    private static final Map<String,Media> REVIEWED = Map.of(
        // Q6755207 / P18
        "513b03504cd1105b405918a3687407013040f00101f9019c7f82000000000092030f4e67c5a92048c3a06e682053c6a16e",
        bundled("marble-mountains", "Marble Mountains View 3.JPG", "Dragfyre", "CC BY-SA 3.0", "by-sa/3.0"),
        // Q5305270 / P18
        "5118fb4edc950e5b4059c8b01ab8a80f3040f00102f901364b6a290000000092030c43e1baa7752052e1bb936e67",
        bundled("dragon-bridge", "Cầu Rồng.jpg", "Bùi Thụy Đào Nguyên", "CC BY-SA 3.0", "by-sa/3.0"),
        // Q131186991 has no P18. Selected from Commons Category:Hải Vân Quan.
        "513fb9110e67085b4059c89da63110303040f00102f901abfacc1b0000000092030f48e1baa3692056c3a26e205175616e",
        bundled("hai-van-quan", "Fortress on top of the Hai Van Pass - Hải Vân Quan (2024) - img 05.jpg",
                "Chainwit.", "CC BY 4.0", "by/4.0")
    );

    private static Media bundled(String path,String title,String author,String license,String code) {
        return new Media("/images/"+path+".jpg", source(title), author, license,
                "https://creativecommons.org/licenses/"+code+"/", title);
    }

    Optional<Media> reviewed(String id) { return Optional.ofNullable(REVIEWED.get(id)); }

    interface Fetch { JsonNode get(String url) throws IOException, InterruptedException; }
    private final Fetch fetch;

    WikimediaImages(Fetch fetch) { this.fetch=fetch; }

    WikimediaImages(ObjectMapper json,HttpClient client) {
        this(url -> {
            // Never forward Geoapify headers to Wikimedia.
            var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5))
                    .header("User-Agent","YourTrip/1.0 (Vietnam travel planner; Wikimedia image resolver)")
                    .GET().build();
            var response = client.send(request,HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode()!=200) throw new IOException("Wikimedia unavailable");
            return json.readTree(response.body());
        });
    }

    Optional<Media> resolve(JsonNode refs) throws InterruptedException {
        String reference=refs.path("wikimedia_commons").asString("").strip();
        String image=refs.path("image").asString("").strip();
        String fileName=commonsFile(image).or(()->commonsFile(reference)).orElse("");
        if(!fileName.isBlank()) {
            try {
                var result=commons(fileName);
                if(result.isPresent())return result;
            } catch(IOException | tools.jackson.core.JacksonException ignored) {
                // Try other explicit references to the same feature.
            }
        }
        String qid = refs.path("wikidata").asString("");
        String wiki = refs.path("wikipedia").asString("");
        try {
            if (qid.matches("Q[1-9][0-9]{0,14}")) {
                var entity = fetch.get("https://www.wikidata.org/wiki/Special:EntityData/"+qid+".json")
                        .path("entities").path(qid);
                for (var claim : entity.path("claims").path("P18")) {
                    if ("deprecated".equals(claim.path("rank").asString(""))) continue;
                    String file = claim.path("mainsnak").path("datavalue").path("value").asString("");
                    if (!file.isBlank()) {
                        var result = commons(file);
                        if (result.isPresent()) return result;
                        break;
                    }
                }
            }
        } catch (IOException | tools.jackson.core.JacksonException ignored) {
            // The exact Wikipedia reference can still work independently.
        }
        if (wiki.matches("[a-z]{2,12}(?:-[a-z]+)?:[^|]{1,400}")) {
            String[] parts = wiki.split(":",2);
            try {
                var pages = fetch.get("https://"+parts[0]+".wikipedia.org/w/api.php?action=query&format=json"
                        +"&prop=pageimages&pilicense=free&piprop=name&redirects=1&titles="+encode(parts[1]))
                        .path("query").path("pages");
                for (var page : pages) {
                    String file = page.path("pageimage").asString("");
                    if (!file.isBlank()) return commons(file);
                }
            } catch (IOException | tools.jackson.core.JacksonException ignored) {
                // No verified image available.
            }
        }
        if(reference.startsWith("Category:") && !reference.contains("|") && reference.length()<400) {
            try {
                var pages=fetch.get("https://commons.wikimedia.org/w/api.php?action=query&format=json"
                        +"&prop=pageimages&pilicense=free&piprop=name&titles="+encode(reference))
                        .path("query").path("pages");
                for(var page:pages) {
                    String file=page.path("pageimage").asString("");
                    if(!file.isBlank())return commons(file);
                }
            } catch(IOException | tools.jackson.core.JacksonException ignored) {
                // No representative image. Do not pick a random member of the category.
            }
        }
        return Optional.empty();
    }

    static Optional<String> commonsFile(String ref) {
        String name=ref;
        if(TicketCatalog.webUrl(ref)) {
            var uri=URI.create(ref);
            String path=uri.getPath();
            if("commons.wikimedia.org".equalsIgnoreCase(uri.getHost()) && path.startsWith("/wiki/File:"))
                name=path.substring("/wiki/".length());
            else if(("upload.wikimedia.org".equalsIgnoreCase(uri.getHost()) || "thumb.wikimedia.org".equalsIgnoreCase(uri.getHost()))
                    && path.startsWith("/wikipedia/commons/")) {
                String[] parts=path.split("/");
                if(parts.length<6)return Optional.empty();
                name="File:"+parts[parts.length-(path.contains("/thumb/")?2:1)];
            }
        }
        if(!name.startsWith("File:") || name.length()>450)return Optional.empty();
        String file=name.substring(5).strip();
        return file.matches("(?i)[^|/]+[.](jpg|jpeg|webp|png)")?Optional.of(file):Optional.empty();
    }

    private Optional<Media> commons(String file) throws IOException, InterruptedException {
        if (!file.toLowerCase(Locale.ROOT).matches("[^|]+\\.(jpg|jpeg|webp|png)")) return Optional.empty();
        var pages = fetch.get("https://commons.wikimedia.org/w/api.php?action=query&format=json"
                +"&prop=imageinfo&iiprop=url%7Cextmetadata&iiurlwidth=960&titles="+encode("File:"+file))
                .path("query").path("pages");
        for (var page : pages) {
            var info = page.path("imageinfo").path(0);
            var meta = info.path("extmetadata");
            String image = info.path("thumburl").asString("");
            if (image.isBlank()) image=info.path("url").asString("");
            String author = field(meta,"Artist");
            String attribution = field(meta,"Attribution");
            if (!attribution.isBlank() && !author.contains(attribution))
                author = attribution.contains(author) ? attribution : author+" · "+attribution;
            String license = field(meta,"LicenseShortName");
            String link = field(meta,"LicenseUrl").replaceFirst("^http:", "https:");
            if (!(image.startsWith("https://upload.wikimedia.org/") || image.startsWith("https://thumb.wikimedia.org/"))
                    || !TicketCatalog.webUrl(image) || author.isBlank()
                    || !link.matches("https://creativecommons.org/(licenses/(by|by-sa)|publicdomain/zero)/[0-9.]+/?.*")
                    || license.isBlank()) return Optional.empty();
            return Optional.of(new Media(image,source(file),author,license,link,file));
        }
        return Optional.empty();
    }

    private static String field(JsonNode meta,String name) {
        String html = meta.path(name).path("value").asString("");
        return HtmlUtils.htmlUnescape(html.replaceAll("<[^>]*>"," ")).replaceAll("\\s+"," ").strip();
    }

    private static String encode(String text) {
        return URLEncoder.encode(text,StandardCharsets.UTF_8).replace("+","%20");
    }

    static String source(String title) {
        return "https://commons.wikimedia.org/wiki/File:"+encode(title.replace(' ','_'));
    }
}
