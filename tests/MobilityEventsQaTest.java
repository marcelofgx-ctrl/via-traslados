package uy.viatraslados.conductor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MobilityEventsQaTest {
    static int checks;
    static void check(boolean value) {
        checks++;
        if (!value) throw new AssertionError("check "+checks);
    }
    static final class Store implements MobilityEventsQa.Store {
        final Map<String,Set<String>> rows=new HashMap<>();
        boolean fail;
        public boolean seen(String account,String id) { return rows.getOrDefault(account,Set.of()).contains(id); }
        public boolean mark(String account,String id) {
            if (fail) return false;
            rows.computeIfAbsent(account,k->new HashSet<>()).add(id); return true;
        }
    }
    static Map<String,Object> event(String id,String booking,String kind) {
        return Map.of("id",eventId(id),"bookingId",booking,"kind",kind,"createdAt",1800000000L);
    }
    static String eventId(String id) { return "mob1_"+String.format("%-43s",id).replace(' ','_'); }
    static String cursor(int i) { return "abcdefghijklmnop."+String.format("%022d",i); }
    static Map<String,Object> page(List<?> events,String next) {
        Map<String,Object> m=new LinkedHashMap<>();
        m.put("events",events); m.put("nextCursor",next); return m;
    }
    static final class Server implements MobilityRepositoryQa.Transport {
        final List<Map<String,Object>> pending=new ArrayList<>();
        final List<String> paths=new ArrayList<>();
        int listStatus=200,ackStatus=200,posts;
        boolean invalidAck;
        public MobilityRepositoryQa.Response request(String method,String path,Map<String,Object> body) {
            paths.add(method+" "+path);
            if (method.equals("GET")) {
                if (listStatus!=200) return new MobilityRepositoryQa.Response(listStatus,null);
                return new MobilityRepositoryQa.Response(200,page(new ArrayList<>(pending),null));
            }
            posts++;
            check(path.equals("/api/operator/mobility-events/ack"));
            check(body.keySet().equals(Set.of("eventId","bookingId","kind")));
            if (ackStatus!=200) return new MobilityRepositoryQa.Response(ackStatus,null);
            if (!invalidAck) pending.removeIf(e->e.get("id").equals(body.get("eventId")));
            return new MobilityRepositoryQa.Response(200,Map.of("acknowledged",!invalidAck));
        }
    }
    static void continuationTests() throws Exception {
        MobilityQa.Actor admin=new MobilityQa.Actor("admin",true,true,1);
        MobilityQa.Actor[] current={admin};
        List<String> paths=new ArrayList<>(), alerts=new ArrayList<>();
        int[] ackStatus={503};
        boolean[] late={false};
        MobilityRepositoryQa.Transport transport=(method,path,body)->{
            paths.add(method+" "+path);
            if (method.equals("POST")) return new MobilityRepositoryQa.Response(ackStatus[0],
                Map.of("acknowledged",true));
            int index=0;
            for (int i=1;i<=4;i++) if (path.endsWith(cursor(i))) index=i;
            if (index==0 && late[0])
                return new MobilityRepositoryQa.Response(200,page(List.of(event("late","earlier","requested")),null));
            if (index<4) return new MobilityRepositoryQa.Response(200,page(List.of(),cursor(index+1)));
            return new MobilityRepositoryQa.Response(200,page(List.of(event("own","later","assigned")),null));
        };
        Store store=new Store();
        MobilityEventsQa.Sink sink=(tag,recipient,booking,kind)->{alerts.add(tag);return true;};
        MobilityEventsQa consumer=MobilityEventsQa.injected("qa-one",()->current[0],transport,store,sink);
        check(consumer.poll()==MobilityEventsQa.Outcome.RETRY && paths.size()==4);
        check(consumer.poll()==MobilityEventsQa.Outcome.RETRY && paths.get(4).endsWith(cursor(4)));
        check(alerts.size()==1);
        ackStatus[0]=200;
        check(consumer.poll()==MobilityEventsQa.Outcome.PROCESSED && alerts.size()==1);
        late[0]=true;
        check(consumer.poll()==MobilityEventsQa.Outcome.PROCESSED && alerts.size()==2);
        check(paths.get(paths.size()-2).endsWith("limit=25"));

        late[0]=false;
        paths.clear();
        MobilityEventsQa restarted=MobilityEventsQa.injected("qa-one",()->current[0],transport,store,sink);
        check(restarted.poll()==MobilityEventsQa.Outcome.RETRY && paths.get(0).endsWith("limit=25"));
        current[0]=new MobilityQa.Actor("admin",true,true,2);
        paths.clear();
        check(restarted.poll()==MobilityEventsQa.Outcome.RETRY && paths.get(0).endsWith("limit=25"));
        current[0]=new MobilityQa.Actor("admin",false,true,2);
        check(restarted.poll()==MobilityEventsQa.Outcome.UNAUTHENTICATED);
        current[0]=admin;
        paths.clear();
        check(restarted.poll()==MobilityEventsQa.Outcome.RETRY && paths.get(0).endsWith("limit=25"));
        current[0]=new MobilityQa.Actor("admin",true,false,1);
        paths.clear();
        check(restarted.poll()==MobilityEventsQa.Outcome.RETRY && paths.get(0).endsWith("limit=25"));
        current[0]=new MobilityQa.Actor("other",true,false,1);
        paths.clear();
        check(restarted.poll()==MobilityEventsQa.Outcome.RETRY && paths.get(0).endsWith("limit=25"));
        paths.clear();
        MobilityEventsQa different=MobilityEventsQa.injected("qa-two",()->current[0],transport,store,sink);
        check(different.poll()==MobilityEventsQa.Outcome.RETRY && paths.get(0).endsWith("limit=25"));
        different.disable();
        int afterDisable=paths.size();
        check(different.poll()==MobilityEventsQa.Outcome.DISABLED && paths.size()==afterDisable);

        MobilityQa.Actor[] switched={admin};
        List<String> switchPaths=new ArrayList<>();
        MobilityRepositoryQa.Transport switchWire=(method,path,body)->{
            switchPaths.add(path);
            if (path.contains("cursor=")) switched[0]=new MobilityQa.Actor("other",true,false,1);
            return new MobilityRepositoryQa.Response(200,page(List.of(),cursor(1)));
        };
        MobilityEventsQa changing=MobilityEventsQa.injected("qa",()->switched[0],switchWire,new Store(),sink);
        check(changing.poll()==MobilityEventsQa.Outcome.RETRY);
        switchPaths.clear();
        check(changing.poll()==MobilityEventsQa.Outcome.RETRY && switchPaths.get(0).endsWith("limit=25"));

        List<String> parallelPaths=new ArrayList<>();
        MobilityRepositoryQa.Transport parallelWire=(method,path,body)->{
            parallelPaths.add(path);
            int index=path.contains("cursor=")?Integer.parseInt(path.substring(path.length()-2)):0;
            return new MobilityRepositoryQa.Response(200,page(List.of(),index<7?cursor(index+1):null));
        };
        MobilityEventsQa parallel=MobilityEventsQa.injected("qa",()->admin,parallelWire,new Store(),sink);
        Thread first=new Thread(parallel::poll),second=new Thread(parallel::poll);
        first.start(); second.start(); first.join(); second.join();
        check(parallelPaths.size()==8 && parallelPaths.get(0).endsWith("limit=25")
            && parallelPaths.get(4).endsWith(cursor(4)));

        List<String> invalidPaths=new ArrayList<>();
        MobilityRepositoryQa.Transport invalid=(method,path,body)->{
            invalidPaths.add(path);
            if (path.contains("cursor=")) return new MobilityRepositoryQa.Response(400,Map.of("error","invalid_cursor"));
            return new MobilityRepositoryQa.Response(200,page(List.of(),cursor(9)));
        };
        MobilityEventsQa bad=MobilityEventsQa.injected("qa",()->admin,invalid,new Store(),sink);
        check(bad.poll()==MobilityEventsQa.Outcome.RETRY && invalidPaths.size()==2);
        check(bad.poll()==MobilityEventsQa.Outcome.RETRY && invalidPaths.size()==4
            && invalidPaths.get(2).endsWith("limit=25"));
        List<String> revokedPaths=new ArrayList<>();
        MobilityRepositoryQa.Transport revoked=(method,path,body)->{
            revokedPaths.add(path);
            return path.contains("cursor=") ? new MobilityRepositoryQa.Response(401,null)
                : new MobilityRepositoryQa.Response(200,page(List.of(),cursor(9)));
        };
        MobilityEventsQa revokedConsumer=MobilityEventsQa.injected("qa",()->admin,revoked,new Store(),sink);
        check(revokedConsumer.poll()==MobilityEventsQa.Outcome.UNAUTHENTICATED);
        check(revokedConsumer.poll()==MobilityEventsQa.Outcome.UNAUTHENTICATED
            && revokedPaths.get(2).endsWith("limit=25"));
        for (String invalidValue:List.of("abc",cursor(1)+".x","abcdefghijklmnop.short",
                "abcdefghijklmnop."+ "a".repeat(769),"abcdefghijklmnop."+ "a".repeat(21)+"=")) {
            MobilityRepositoryQa.Transport wire=(method,path,body)->new MobilityRepositoryQa.Response(200,page(List.of(),invalidValue));
            check(MobilityEventsQa.injected("qa",()->admin,wire,new Store(),sink).poll()==MobilityEventsQa.Outcome.RETRY);
        }
        int[] calls={0};
        MobilityRepositoryQa.Transport repeated=(method,path,body)->{
            calls[0]++;
            return new MobilityRepositoryQa.Response(200,page(List.of(),cursor(1)));
        };
        MobilityEventsQa cycle=MobilityEventsQa.injected("qa",()->admin,repeated,new Store(),sink);
        check(cycle.poll()==MobilityEventsQa.Outcome.RETRY && calls[0]==2);
        MobilityQa.Actor driver=new MobilityQa.Actor("driver",true,false,1);
        MobilityRepositoryQa.Transport deniedKind=(method,path,body)->new MobilityRepositoryQa.Response(200,
            page(List.of(event("bad-kind","booking","requested")),null));
        int before=alerts.size();
        check(MobilityEventsQa.injected("qa",()->driver,deniedKind,new Store(),sink).poll()==MobilityEventsQa.Outcome.RETRY
            && alerts.size()==before);
        int[] stalePosts={0},staleAlerts={0};
        MobilityRepositoryQa.Transport stale=(method,path,body)->{
            if (method.equals("POST")) { stalePosts[0]++; return new MobilityRepositoryQa.Response(404,null); }
            return new MobilityRepositoryQa.Response(200,page(List.of(event("stale","b","assigned")),null));
        };
        MobilityEventsQa staleConsumer=MobilityEventsQa.injected("qa",()->admin,stale,new Store(),
            (tag,recipient,booking,kind)->{staleAlerts[0]++; return true;});
        check(staleConsumer.poll()==MobilityEventsQa.Outcome.PROCESSED
            && staleConsumer.poll()==MobilityEventsQa.Outcome.PROCESSED
            && stalePosts[0]==2 && staleAlerts[0]==1);
    }
    public static void main(String[] args) throws Exception {
        MobilityQa.Actor admin=new MobilityQa.Actor("admin",true,true,1);
        MobilityQa.Actor other=new MobilityQa.Actor("other",true,false,1);
        MobilityQa.Actor[] current={admin};
        Store store=new Store();
        Server server=new Server();
        server.pending.add(event("e1","b1","requested"));
        List<String> tags=new ArrayList<>();
        MobilityEventsQa.Sink sink=(tag,recipient,booking,kind)->{ tags.add(tag); return true; };
        MobilityEventsQa consumer=MobilityEventsQa.injected("synthetic",()->current[0],server,store,sink);
        check(MobilityEventsQa.disabled().poll()==MobilityEventsQa.Outcome.DISABLED);
        server.ackStatus=503;
        check(consumer.poll()==MobilityEventsQa.Outcome.RETRY);
        check(tags.size()==1 && server.posts==1 && server.pending.size()==1);
        check(tags.get(0).equals(MobilityEventsQa.stableTag("synthetic","admin",eventId("e1"))));
        server.ackStatus=200;
        MobilityEventsQa restarted=MobilityEventsQa.injected("synthetic",()->current[0],server,store,sink);
        check(restarted.poll()==MobilityEventsQa.Outcome.PROCESSED);
        check(tags.size()==1 && server.posts==2 && server.pending.isEmpty());
        check(server.paths.get(0).equals("GET /api/operator/mobility-events?limit=25"));
        check(server.paths.get(2).equals("GET /api/operator/mobility-events?limit=25"));
        server.pending.add(event("e2","b1","requested"));
        check(restarted.poll()==MobilityEventsQa.Outcome.PROCESSED && tags.size()==2);

        Store failed=new Store(); failed.fail=true;
        Server failing=new Server(); failing.pending.add(event("e3","b1","quoted"));
        MobilityEventsQa bad=MobilityEventsQa.injected("synthetic",()->current[0],failing,failed,sink);
        check(bad.poll()==MobilityEventsQa.Outcome.RETRY && failing.posts==0);
        failed.fail=false;
        check(bad.poll()==MobilityEventsQa.Outcome.PROCESSED && failing.posts==1);
        check(tags.get(2).equals(tags.get(3)));
        Server unauthorized=new Server(); unauthorized.pending.add(event("e4","b2","confirmed"));
        check(MobilityEventsQa.injected("synthetic",()->current[0],unauthorized,new Store(),sink).poll()
            ==MobilityEventsQa.Outcome.PROCESSED && unauthorized.posts==1);
        unauthorized.pending.add(event("e4","b2","confirmed"));
        for (int code:new int[]{401,403,404}) {
            unauthorized.listStatus=code;
            MobilityEventsQa.Outcome expected=code==401?MobilityEventsQa.Outcome.UNAUTHENTICATED:
                code==403?MobilityEventsQa.Outcome.FORBIDDEN:MobilityEventsQa.Outcome.NOT_FOUND;
            check(MobilityEventsQa.injected("synthetic",()->current[0],unauthorized,new Store(),sink).poll()==expected);
        }
        unauthorized.listStatus=200; unauthorized.ackStatus=403;
        check(MobilityEventsQa.injected("synthetic",()->current[0],unauthorized,new Store(),sink).poll()==MobilityEventsQa.Outcome.FORBIDDEN);
        unauthorized.ackStatus=401;
        check(MobilityEventsQa.injected("synthetic",()->current[0],unauthorized,new Store(),sink).poll()==MobilityEventsQa.Outcome.UNAUTHENTICATED);
        Server sessionChange=new Server(); sessionChange.pending.add(event("e5","b1","assigned"));
        Store changedStore=new Store();
        MobilityEventsQa changed=MobilityEventsQa.injected("synthetic",()->current[0],sessionChange,changedStore,
            (tag,recipient,booking,kind)->{ current[0]=other; return true; });
        check(changed.poll()==MobilityEventsQa.Outcome.RETRY && sessionChange.posts==0);
        check(!changedStore.seen(MobilityEventsQa.stableTag("synthetic","admin",""),eventId("e5")));
        current[0]=admin;
        MobilityEventsQa renewed=MobilityEventsQa.injected("synthetic",()->current[0],(method,path,body)->{
            current[0]=new MobilityQa.Actor("admin",true,true,2);
            return new MobilityRepositoryQa.Response(200,page(List.of(),null));
        },new Store(),sink);
        check(renewed.poll()==MobilityEventsQa.Outcome.RETRY);
        current[0]=admin;
        List<String> visited=new ArrayList<>();
        MobilityRepositoryQa.Transport pages=(method,path,body)->{
            visited.add(path);
            return new MobilityRepositoryQa.Response(200,path.endsWith("limit=25")
                ?page(List.of(),cursor(1)):page(List.of(),null));
        };
        MobilityEventsQa paged=MobilityEventsQa.injected("synthetic",()->current[0],pages,new Store(),sink);
        check(paged.poll()==MobilityEventsQa.Outcome.PROCESSED);
        check(visited.equals(List.of("/api/operator/mobility-events?limit=25","/api/operator/mobility-events?limit=25&cursor="+cursor(1))));
        MobilityRepositoryQa.Transport invalidCursor=(method,path,body)->new MobilityRepositoryQa.Response(200,
            page(List.of(event("e9","b1","assigned")),"x+/="));
        check(MobilityEventsQa.injected("synthetic",()->admin,invalidCursor,new Store(),sink).poll()==MobilityEventsQa.Outcome.RETRY);
        MobilityRepositoryQa.Transport invalidId=(method,path,body)->new MobilityRepositoryQa.Response(200,
            page(List.of(Map.of("id","bad","bookingId","b1","kind","assigned","createdAt",1)),null));
        check(MobilityEventsQa.injected("synthetic",()->admin,invalidId,new Store(),sink).poll()==MobilityEventsQa.Outcome.RETRY);
        MobilityRepositoryQa.Transport invalidBooking=(method,path,body)->new MobilityRepositoryQa.Response(200,
            page(List.of(event("e9","bad/id","assigned")),null));
        check(MobilityEventsQa.injected("synthetic",()->admin,invalidBooking,new Store(),sink).poll()==MobilityEventsQa.Outcome.RETRY);
        visited.clear(); check(paged.poll()==MobilityEventsQa.Outcome.PROCESSED && visited.get(0).endsWith("limit=25"));
        List<String> rootPaths=new ArrayList<>();
        int[] rootReads={0};
        MobilityRepositoryQa.Transport late=(method,path,body)->{
            rootPaths.add(method+" "+path);
            if (method.equals("POST")) return new MobilityRepositoryQa.Response(200,Map.of("acknowledged",true));
            rootReads[0]++;
            return new MobilityRepositoryQa.Response(200,rootReads[0]==1
                ?page(List.of(event("z","b1","quoted")),cursor(2))
                :page(List.of(event("a","b1","requested")),null));
        };
        check(MobilityEventsQa.injected("synthetic",()->admin,late,new Store(),sink).poll()==MobilityEventsQa.Outcome.PROCESSED);
        check(rootPaths.get(2).equals("GET /api/operator/mobility-events?limit=25&cursor="+cursor(2)));
        check(rootPaths.size()==4);
        int[] bounded={0};
        MobilityRepositoryQa.Transport endless=(method,path,body)->{
            bounded[0]++;
            return new MobilityRepositoryQa.Response(200,page(List.of(),cursor(bounded[0])));
        };
        check(MobilityEventsQa.injected("synthetic",()->admin,endless,new Store(),sink).poll()==MobilityEventsQa.Outcome.RETRY);
        check(bounded[0]==4);
        Server concurrent=new Server(); concurrent.pending.add(event("e6","b1","cancelled"));
        Store shared=new Store(); int[] delivered={0};
        MobilityEventsQa.Sink single=(tag,recipient,booking,kind)->{delivered[0]++;return true;};
        MobilityEventsQa a=MobilityEventsQa.injected("synthetic",()->admin,concurrent,shared,single);
        MobilityEventsQa b=MobilityEventsQa.injected("synthetic",()->admin,concurrent,shared,single);
        Thread t1=new Thread(a::poll),t2=new Thread(b::poll); t1.start();t2.start();t1.join();t2.join();
        check(delivered[0]==1 && concurrent.posts==1);
        Server malformed=new Server(); malformed.pending.add(event("e7","b1","unknown"));
        check(MobilityEventsQa.injected("synthetic",()->admin,malformed,new Store(),sink).poll()==MobilityEventsQa.Outcome.RETRY);
        check(malformed.posts==0);
        Server noAck=new Server(); noAck.pending.add(event("e9","b1","accepted")); noAck.invalidAck=true;
        check(MobilityEventsQa.injected("synthetic",()->admin,noAck,new Store(),sink).poll()==MobilityEventsQa.Outcome.RETRY);
        check(noAck.pending.size()==1);
        Store accounts=new Store();
        Server sameId=new Server(); sameId.pending.add(event("shared","b1","assigned"));
        check(MobilityEventsQa.injected("synthetic",()->admin,sameId,accounts,sink).poll()==MobilityEventsQa.Outcome.PROCESSED);
        sameId.pending.add(event("shared","b1","assigned"));
        int before=tags.size();
        check(MobilityEventsQa.injected("synthetic",()->other,sameId,accounts,sink).poll()==MobilityEventsQa.Outcome.PROCESSED);
        check(tags.size()==before+1 && tags.get(before).equals(MobilityEventsQa.stableTag("synthetic","other",eventId("shared"))));
        Server expired=new Server(); expired.pending.add(event("e8","b1","confirmed")); expired.ackStatus=404;
        check(MobilityEventsQa.injected("synthetic",()->admin,expired,new Store(),sink).poll()==MobilityEventsQa.Outcome.PROCESSED);
        List<String> staleCalls=new ArrayList<>();
        MobilityRepositoryQa.Transport stale=(method,path,body)->{
            staleCalls.add(method+" "+path);
            if (method.equals("POST"))
                return new MobilityRepositoryQa.Response(eventId("old-event").equals(body.get("eventId"))?404:200,
                    Map.of("acknowledged",true));
            if (path.contains("cursor=")) return new MobilityRepositoryQa.Response(200,
                page(List.of(event("new-event","new-booking","confirmed")),null));
            return new MobilityRepositoryQa.Response(200,page(List.of(event("old-event","old-booking","assigned")),cursor(3)));
        };
        check(MobilityEventsQa.injected("synthetic",()->admin,stale,new Store(),sink).poll()==MobilityEventsQa.Outcome.PROCESSED);
        check(staleCalls.size()==4 && staleCalls.get(2).contains("cursor="+cursor(3)));
        continuationTests();
        System.out.println("MobilityEventsQaTest: "+checks+" checks passed");
    }
}
