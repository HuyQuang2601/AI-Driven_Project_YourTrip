package com.yourtrip.backend.destination.pricing;

import static com.yourtrip.backend.destination.DefaultRegion.REGION;
import com.yourtrip.backend.account.Accounts;
import com.yourtrip.backend.destination.pricing.TicketCatalog.*;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/tickets")
public class AdminTicketController {
    private final Accounts accounts;
    private final JdbcClient db;
    private final TicketCatalog catalog;

    public AdminTicketController(Accounts accounts,JdbcClient db,TicketCatalog catalog) {
        this.accounts=accounts;
        this.db=db;
        this.catalog=catalog;
    }

    public record Update(String geoapifyPlaceId,String fareCode,String ticketLabel,PriceType priceType,
                         Long amount,Unit unit,String sourceUrl,LocalDate checkedAt,Ticket expected) {}

    @PutMapping
    public Ticket update(@RequestBody Update input) {
        accounts.requireAdmin();
        String id=input.geoapifyPlaceId();
        String code=input.fareCode();
        var old=input.expected();
        if(id==null || id.isBlank() || code==null || !code.matches("[A-Z][A-Z0-9_]{0,39}") ||
                input.ticketLabel()==null || input.ticketLabel().length()>180 ||
                (input.unit()!=Unit.PERSON && input.unit()!=Unit.VISIT) ||
                (old!=null && old.costKind()!=CostKind.ADMISSION) ||
                input.sourceUrl()==null || input.sourceUrl().length()>2048 ||
                input.priceType()==PriceType.UNKNOWN || input.priceType()==PriceType.VARIABLE ||
                input.checkedAt()==null || input.checkedAt().isAfter(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"))) ||
                (old!=null && old.checkedAt()!=null && input.checkedAt().isBefore(old.checkedAt())))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String category=db.sql("""
            SELECT d.category FROM destination d JOIN area a ON a.id=d.area_id
                WHERE d.region_verified AND a.city=? AND BINARY d.geoapify_id=BINARY ?
            """).params(REGION.city(),id).query(String.class).optional()
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        var standard=catalog.find(id);
        var kind=standard==null ? CostKind.of(category) : standard.costKind();
        if(kind!=CostKind.ADMISSION && kind!=CostKind.GENERAL)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        try {
            boolean retainDates=old!=null && old.validity()==Validity.CURRENT;
            var ticket=new Ticket(id,input.priceType(),input.amount(),"VND",null,input.ticketLabel().strip(),
                input.sourceUrl().strip(),input.checkedAt(),input.unit(),
                retainDates?old.effectiveFrom():null,retainDates?old.effectiveTo():null,code,
                code.equals("CHILD")?"trẻ em":old==null?null:old.audience(),
                retainDates?old.tariffYear():null,old==null?null:old.admissionGroup(),CostKind.ADMISSION,Basis.UNIT,null,old==null?null:old.conditions(),null);
            if(!catalog.save(ticket,old)) throw new ResponseStatusException(HttpStatus.CONFLICT);
            return ticket;
        } catch(IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        } catch(IOException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
    }
}
