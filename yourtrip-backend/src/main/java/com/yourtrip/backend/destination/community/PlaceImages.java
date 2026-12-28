package com.yourtrip.backend.destination.community;

import com.yourtrip.backend.destination.pricing.TicketCatalog;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import com.yourtrip.backend.account.Accounts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/admin/images")
public class PlaceImages {
    public record Image(String imageUrl,String sourceUrl,String credit,String license,String licenseUrl) {}
    public record Edit(Image image,Image expected) {}
    private final Accounts accounts;
    private final PlaceRatings ratings;
    private final ObjectMapper json;
    private final Path path;
    private volatile Map<String,Image> data;

    public PlaceImages(Accounts accounts,PlaceRatings ratings,ObjectMapper json,
            @Value("${yourtrip.images.file:${user.home}/.yourtrip/place-images.json}") String file) throws IOException {
        this.accounts=accounts;this.ratings=ratings;this.json=json;
        path=Path.of(file).toAbsolutePath().normalize();
        data=read();
    }
    private Map<String,Image> read() throws IOException {
        if(Files.notExists(path))return new HashMap<>();
        Map<String,Image> images=json.readValue(Files.readAllBytes(path),
                json.getTypeFactory().constructMapType(HashMap.class,String.class,Image.class));
        images.values().forEach(PlaceImages::validate);
        return images;
    }
    public Image find(String geo,long id){return data.get(geo==null?"local:"+id:geo);}
    private static boolean url(String s){
        return s!=null && s.length()<=2048 && s.startsWith("https://") && TicketCatalog.webUrl(s)
                && !s.matches("(?i).*[?&](api[_-]?key|key|access_token)=.*");
    }
    private static void validate(Image image){
        if(image==null || !url(image.imageUrl()) || !url(image.sourceUrl())
                || image.credit()==null || image.credit().isBlank() || image.credit().length()>200
                || image.license()==null || image.license().isBlank() || image.license().length()>150
                || image.licenseUrl()!=null && !image.licenseUrl().isBlank() && !url(image.licenseUrl()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public synchronized void save(@PathVariable long id,@RequestBody Edit edit) throws IOException {
        accounts.requireAdmin();
        String key=ratings.key(id);
        if(edit.image()!=null)validate(edit.image());
        else if(edit.expected()==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        Files.createDirectories(path.getParent());
        try(var channel=FileChannel.open(path.resolveSibling(path.getFileName()+".lock"),
                    StandardOpenOption.CREATE,StandardOpenOption.WRITE);var lock=channel.lock()){
            var next=read();
            if(!Objects.equals(next.get(key),edit.expected())){
                data=next;
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
            if(edit.image()==null)next.remove(key);else next.put(key,edit.image());
            var tmp=Files.createTempFile(path.getParent(),"images-", ".tmp");
            try{
                Files.write(tmp,json.writerWithDefaultPrettyPrinter().writeValueAsBytes(next));
                Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                data=next;
            } finally { Files.deleteIfExists(tmp); }
        }
    }
}
