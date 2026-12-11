package org.mlodzirazem.panel.services.panelapi.api.v1.bodies;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.CallerResolver;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.core.error.InvalidInputException;
import org.mlodzirazem.panel.services.panelapi.core.error.NotFoundException;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyMembershipRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.MemberStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@RestController
@RequestMapping("/bodies/{bodyId}/leave")
@RequiredArgsConstructor
@Transactional
public class BodyLeaveController {
    private final CallerResolver callers;
    private final TBodyRepository bodies;
    private final TBodyMembershipRepository memberships;
    private final JdbcClient jdbc;
    private final Clock clock;
    public record Person(long id,String name,boolean away) {}
    public record Period(long id,long memberId,LocalDate start,LocalDate end) {}
    public record Calendar(String bodyName,long ownId,int year,List<Person> people,List<Period> periods) {}
    public record Input(@Nullable LocalDate start,@Nullable LocalDate end) {}
    private LocalDate today(){return LocalDate.now(clock.withZone(ZoneId.of("Europe/Warsaw")));}
    private long requireMember(long bodyId){
        var caller=callers.require();
        if(caller.member().getStatus()!=MemberStatus.ACTIVE || memberships.findActiveByBodyId(bodyId,today()).stream().noneMatch(m->m.getMember().getId().equals(caller.id())))
            throw new ForbiddenException("Kalendarz urlopów jest dostępny dla aktualnych członków organu.");
        return caller.id();
    }
    @GetMapping
    @Transactional(readOnly=true)
    public Calendar list(@PathVariable("bodyId") long bodyId,@RequestParam("year") int year){
        long actor=requireMember(bodyId);
        if(year<2000||year>2100)throw new InvalidInputException("YEAR_INVALID","Nieprawidłowy rok.");
        var body=bodies.findById(bodyId).orElseThrow(()->new NotFoundException("Body",bodyId));
        var active=memberships.findActiveByBodyId(bodyId,today()).stream().map(m->m.getMember()).filter(m->m.getStatus()==MemberStatus.ACTIVE).distinct().toList();
        List<Long> ids=active.stream().map(m->m.getId()).toList();
        var away=jdbc.sql("SELECT DISTINCT member_id FROM body_leave_periods WHERE body_id=:body AND cancelled_at IS NULL AND start_date<=:today AND end_date>=:today").param("body",bodyId).param("today",today()).query(Long.class).list();
        List<Person> people=active.stream().map(m->new Person(m.getId(),m.getPreferredNameFirst()+" "+m.getPreferredNameLast(),away.contains(m.getId()))).sorted(java.util.Comparator.comparing(Person::name)).toList();
        List<Period> periods=jdbc.sql("SELECT id,member_id,start_date,end_date FROM body_leave_periods WHERE body_id=:body AND cancelled_at IS NULL AND start_date<=:end AND end_date>=:start ORDER BY start_date,id")
            .param("body",bodyId).param("start",LocalDate.of(year,1,1)).param("end",LocalDate.of(year,12,31))
            .query((rs,n)->new Period(rs.getLong("id"),rs.getLong("member_id"),rs.getObject("start_date",LocalDate.class),rs.getObject("end_date",LocalDate.class))).list().stream().filter(p->ids.contains(p.memberId())).toList();
        return new Calendar(body.getName(),actor,year,people,periods);
    }
    @PostMapping
    public void add(@PathVariable("bodyId") long bodyId,@RequestBody Input input){
        long actor=requireMember(bodyId);
        LocalDate start=input.start(),end=input.end();
        if(start==null||end==null||end.isBefore(start)||start.getYear()<2000||end.getYear()>2100||java.time.temporal.ChronoUnit.DAYS.between(start,end)>366)
            throw new InvalidInputException("LEAVE_DATES_INVALID","Wybierz prawidłowy okres urlopu (maks. 367 dni). ");
        jdbc.sql("INSERT INTO body_leave_periods(body_id,member_id,start_date,end_date) VALUES (:body,:member,:start,:end) ON CONFLICT DO NOTHING")
            .param("body",bodyId).param("member",actor).param("start",start).param("end",end).update();
    }
    @DeleteMapping("/{periodId}")
    public void cancel(@PathVariable("bodyId") long bodyId,@PathVariable("periodId") long periodId){
        long actor=requireMember(bodyId);
        int changed=jdbc.sql("UPDATE body_leave_periods SET cancelled_at=now() WHERE id=:id AND body_id=:body AND member_id=:member AND cancelled_at IS NULL")
            .param("id",periodId).param("body",bodyId).param("member",actor).update();
        if(changed!=1)throw new NotFoundException("Leave period",periodId);
    }
}
