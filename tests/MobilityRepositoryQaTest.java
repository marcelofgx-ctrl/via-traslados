package uy.viatraslados.conductor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class MobilityRepositoryQaTest {
    static int checks;
    static void check(boolean value) { if (!value) throw new AssertionError("check " + (checks+1)); checks++; }
    static Map<String,Object> row(String status, boolean assigned) {
        Map<String,Object> m=new LinkedHashMap<>();
        m.put("id","r1"); m.put("status",status); m.put("serviceType","hourly");
        m.put("assigned",assigned); m.put("assignedDriverId",assigned?"driver":null);
        m.put("canMobilityQuote",status.equals("requested"));
        m.put("canMobilityAssign",status.equals("accepted")&&!assigned);
        m.put("canMobilityConfirm",status.equals("accepted")&&assigned);
        m.put("canQuote",false); m.put("canRelease",false); return m;
    }
    static Map<String,Object> detail(String status, boolean assigned) {
        Map<String,Object> m=row(status,assigned);
        m.put("origin","Punto sintético"); m.put("destination",null); m.put("date","2030-01-01");
        m.put("time","23:00"); m.put("passengers",2); m.put("bags",1); m.put("mobilityMode","hours");
        m.put("requestedDurationMinutes",120); m.put("itineraryNotes","Prueba");
        m.put("price",null); m.put("quote",null); return m;
    }
    static final class Fake implements MobilityRepositoryQa.Transport {
        Map<String,Object> current=detail("requested",false);
        Map<String,Object> payload;
        int mutation=200, reads, posts;
        boolean timeout, failRead, failReadAfterTimeout, badPartial, failReadAfterError;
        public MobilityRepositoryQa.Response request(String method,String path,Map<String,Object> body) throws Exception {
            if (method.equals("GET")) {
                reads++;
                if (failRead) throw new Exception();
                if (path.equals("/api/operator/requests"))
                    return new MobilityRepositoryQa.Response(200,List.of(Map.of("serviceType","ordinary"),row((String)current.get("status"),(Boolean)current.get("assigned"))));
                return new MobilityRepositoryQa.Response(200,current);
            }
            posts++; payload=body;
            if (timeout) { failRead=failReadAfterTimeout; throw new Exception(); }
            if (mutation!=200) {
                if (mutation>=500 && failReadAfterError) failRead=true;
                return new MobilityRepositoryQa.Response(mutation,null);
            }
            String state=path.endsWith("mobility-quote")?"quoted":path.endsWith("mobility-confirm")?"confirmed":path.endsWith("mobility-cancel")?"cancelled":"accepted";
            boolean assigned=path.endsWith("mobility-assign") || Boolean.TRUE.equals(current.get("assigned"));
            current=detail(state,assigned);
            if (path.endsWith("mobility-quote")) {
                Map<String,Object> q=new LinkedHashMap<>();
                q.put("price_uyu",body.get("price")); q.put("included_duration_minutes",body.get("includedDurationMinutes"));
                q.put("included_km",body.get("includedKm")); q.put("extra_time_terms",body.get("extraTimeTerms"));
                q.put("extra_km_terms",body.get("extraKmTerms")); q.put("quote_notes",body.get("quoteNotes"));
                current.put("price",body.get("price")); current.put("quote",q);
            }
            Map<String,Object> partial=new LinkedHashMap<>();
            partial.put("id","r1"); partial.put("status",state); partial.put("serviceType","hourly");
            if (badPartial) partial.put("id","other");
            if (path.endsWith("mobility-quote") || path.endsWith("mobility-assign")) partial.put("assigned",assigned);
            return new MobilityRepositoryQa.Response(200,partial);
        }
    }
    public static void main(String[] args) {
        MobilityQa.Actor admin=new MobilityQa.Actor("admin",true,true,1);
        MobilityQa.Actor driver=new MobilityQa.Actor("driver",true,false,1);
        Fake fake=new Fake();
        MobilityRepositoryQa repo=MobilityRepositoryQa.injected(()->admin,fake,id->id.equals("driver"));
        check(MobilityRepositoryQa.disabled().list().outcome==MobilityRepositoryQa.Outcome.DISABLED);
        MobilityRepositoryQa.Result<List<MobilityRepositoryQa.Row>> list=repo.list();
        check(list.outcome==MobilityRepositoryQa.Outcome.OK && list.value.size()==1);
        MobilityRepositoryQa.Row row=list.value.get(0);
        MobilityRepositoryQa.Detail d=repo.detail("r1").value;
        check(d!=null && d.start.toString().equals("2030-01-01T23:00") && d.end.toString().equals("2030-01-02T01:00"));
        MobilityRepositoryQa.Quote q=new MobilityRepositoryQa.Quote(5000,150,0," hora "," km "," nota ");
        check(q.valid(120) && q.payload().get("extraTimeTerms").equals("hora"));
        check(!new MobilityRepositoryQa.Quote(0,120,null,"a","b","").valid(120));
        check(!new MobilityRepositoryQa.Quote(5000,121,null,"a","b","").valid(120));
        check(!new MobilityRepositoryQa.Quote(5000,120,5001,"a","b","").valid(120));
        check(!new MobilityRepositoryQa.Quote(5000,90,null,"a","b","").valid(120));
        check(!new MobilityRepositoryQa.Quote(5000,120,null," ","b","").valid(120));
        check(new MobilityRepositoryQa.Quote(10000000,1440,5000,"a","b","").valid(120));
        check(!new MobilityRepositoryQa.Quote(10000001,1440,5000,"a","b","").valid(120));
        check(repo.perform(row,d,MobilityRepositoryQa.Action.QUOTE,q,null).outcome==MobilityRepositoryQa.Outcome.OK);
        check(fake.payload.get("includedDurationMinutes").equals(150) && fake.posts==1 && fake.reads==5);
        check(MobilityRepositoryQa.injected(()->driver,fake,id->true).detail("r1").outcome==MobilityRepositoryQa.Outcome.DENIED);
        check(MobilityRepositoryQa.injected(()->driver,fake,id->true).list().value.isEmpty());
        fake.current=detail("accepted",false); row=repo.list().value.get(0); d=repo.detail("r1").value;
        check(repo.perform(row,d,MobilityRepositoryQa.Action.ASSIGN,null,"other").outcome==MobilityRepositoryQa.Outcome.DENIED);
        check(repo.perform(row,d,MobilityRepositoryQa.Action.ASSIGN,null,"driver").outcome==MobilityRepositoryQa.Outcome.OK);
        check(MobilityRepositoryQa.injected(()->driver,fake,id->true).list().value.size()==1);
        row=repo.list().value.get(0); d=repo.detail("r1").value;
        check(repo.perform(row,d,MobilityRepositoryQa.Action.CONFIRM,null,null).outcome==MobilityRepositoryQa.Outcome.OK);
        row=repo.list().value.get(0); d=repo.detail("r1").value;
        check(repo.perform(row,d,MobilityRepositoryQa.Action.CANCEL,null,null).outcome==MobilityRepositoryQa.Outcome.OK);
        fake.current=detail("requested",false); row=repo.list().value.get(0); d=repo.detail("r1").value;
        fake.mutation=409; int reads=fake.reads;
        check(repo.perform(row,d,MobilityRepositoryQa.Action.QUOTE,q,null).outcome==MobilityRepositoryQa.Outcome.CONFLICT);
        check(fake.reads==reads+3);
        fake.timeout=true; fake.failReadAfterTimeout=true;
        check(repo.perform(row,d,MobilityRepositoryQa.Action.QUOTE,q,null).outcome==MobilityRepositoryQa.Outcome.NETWORK_ERROR);
        int posts=fake.posts;
        check(repo.perform(row,d,MobilityRepositoryQa.Action.QUOTE,q,null).outcome==MobilityRepositoryQa.Outcome.REFRESH_REQUIRED);
        check(fake.posts==posts);
        fake.failRead=false; fake.timeout=false; fake.mutation=503;
        check(repo.detail("r1").outcome==MobilityRepositoryQa.Outcome.OK);
        reads=fake.reads;
        check(repo.perform(row,d,MobilityRepositoryQa.Action.QUOTE,q,null).outcome==MobilityRepositoryQa.Outcome.UNAVAILABLE);
        check(fake.reads==reads+3);
        fake.failReadAfterError=true;
        check(repo.perform(row,d,MobilityRepositoryQa.Action.QUOTE,q,null).outcome==MobilityRepositoryQa.Outcome.UNAVAILABLE);
        check(repo.perform(row,d,MobilityRepositoryQa.Action.QUOTE,q,null).outcome==MobilityRepositoryQa.Outcome.REFRESH_REQUIRED);
        fake.failRead=false; fake.failReadAfterError=false;
        check(repo.detail("r1").outcome==MobilityRepositoryQa.Outcome.OK);
        fake.mutation=403;
        check(repo.perform(row,d,MobilityRepositoryQa.Action.QUOTE,q,null).outcome==MobilityRepositoryQa.Outcome.FORBIDDEN);
        fake.mutation=404;
        check(repo.perform(row,d,MobilityRepositoryQa.Action.QUOTE,q,null).outcome==MobilityRepositoryQa.Outcome.NOT_FOUND);
        fake.mutation=401;
        check(repo.perform(row,d,MobilityRepositoryQa.Action.QUOTE,q,null).outcome==MobilityRepositoryQa.Outcome.UNAUTHENTICATED);
        fake.mutation=200; fake.badPartial=true;
        check(repo.perform(row,d,MobilityRepositoryQa.Action.QUOTE,q,null).outcome==MobilityRepositoryQa.Outcome.INVALID_RESPONSE);
        check(repo.perform(row,d,MobilityRepositoryQa.Action.QUOTE,q,null).outcome==MobilityRepositoryQa.Outcome.REFRESH_REQUIRED);
        fake.current=detail("requested",false);
        fake.badPartial=false;
        check(repo.detail("r1").outcome==MobilityRepositoryQa.Outcome.OK);
        fake.current.put("passengers",3);
        int previous=fake.posts;
        check(repo.perform(row,d,MobilityRepositoryQa.Action.QUOTE,q,null).outcome==MobilityRepositoryQa.Outcome.CONFLICT);
        check(fake.posts==previous);
        System.out.println("MobilityRepositoryQaTest: "+checks+" checks passed");
    }
}
