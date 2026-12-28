package com.yourtrip.backend.account;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class Accounts implements ApplicationRunner {
    public record Credentials(String email,String password,String name) {
        public Credentials(String email,String password) { this(email,password,null); }
    }
    public record User(long id,String email,String role) {}
    private record Row(long id,String email,String role,String passwordHash,boolean locked,long sessionVersion) {}
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private final JdbcClient db;
    private final HttpServletRequest request;
    private final String adminEmail;
    private final String adminPassword;
    private final Pbkdf2PasswordEncoder encoder = Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();

    public Accounts(JdbcClient db,HttpServletRequest request,
                    @Value("${YOURTRIP_ADMIN_EMAIL:}") String adminEmail,
                    @Value("${YOURTRIP_ADMIN_PASSWORD:}") String adminPassword) {
        this.db=db;
        this.request=request;
        this.adminEmail=adminEmail;
        this.adminPassword=adminPassword;
    }

    private String normalize(String email) {
        return email==null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }

    private void insert(Credentials input,String role) {
        String email=normalize(input.email());
        if(email.length()>254 || !EMAIL.matcher(email).matches() || input.password()==null
                || input.password().length()<8 || input.password().length()>128)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String name=input.name()==null ? "" : input.name().strip();
        if(name.length()>120) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        db.sql("INSERT INTO app_account(email,password_hash,role,display_name) VALUES(?,?,?,NULLIF(?,''))")
                .params(email,encoder.encode(input.password()),role,name).update();
    }

    @Override
    public void run(ApplicationArguments args) {
        if(adminEmail.isBlank() && adminPassword.isEmpty()) return;
        try { insert(new Credentials(adminEmail,adminPassword),"ADMIN"); }
        catch(DuplicateKeyException e) {
            if(!"ADMIN".equals(db.sql("SELECT role FROM app_account WHERE email=?")
                    .param(normalize(adminEmail)).query(String.class).single()))
                throw new IllegalStateException("Admin email belongs to a customer");
        }
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public void register(@RequestBody Credentials input) {
        try { insert(input,"CUSTOMER"); }
        catch(DuplicateKeyException e) { throw new ResponseStatusException(HttpStatus.CONFLICT); }
    }

    @PostMapping("/login")
    public User login(@RequestBody Credentials input) {
        var row=db.sql("SELECT id,email,role,password_hash,locked,session_version FROM app_account WHERE email=?")
                .param(normalize(input.email())).query(Row.class).optional();
        if(row.isEmpty() || input.password()==null || input.password().length()>128
                || !encoder.matches(input.password(),row.get().passwordHash()))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        if(row.get().locked()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        var previous=request.getSession(false);
        if(previous!=null) previous.invalidate();
        var user=new User(row.get().id(),row.get().email(),row.get().role());
        request.getSession(true).setAttribute("user",user);
        request.getSession().setAttribute("version",row.get().sessionVersion());
        return user;
    }

    @GetMapping("/me")
    public User current() {
        User user=viewer();
        if(user!=null)return user;
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }

    public User viewer() {
        var session=request.getSession(false);
        if(session!=null && session.getAttribute("user") instanceof User user) {
            if(session.getAttribute("version") instanceof Long version && db.sql("""
                    SELECT EXISTS(SELECT 1 FROM app_account
                        WHERE id=? AND role=? AND locked=false AND session_version=?)
                    """).params(user.id(),user.role(),version).query(Boolean.class).single()) return user;
            session.invalidate();
        }
        return null;
    }

    public void requireAdmin() {
        if(!current().role().equals("ADMIN")) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    @PostMapping(value="/logout", consumes="application/json")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout() {
        var session=request.getSession(false);
        if(session!=null) session.invalidate();
    }
}
