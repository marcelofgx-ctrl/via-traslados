package uy.viatraslados.conductor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class MobilityOpenQaTest {
    static int checks;
    static void check(boolean value) {
        checks++;
        if (!value) throw new AssertionError("check "+checks);
    }
    public static void main(String[] args) {
        MobilityQa.Actor admin=new MobilityQa.Actor("admin",true,true,1);
        MobilityQa.Actor driver=new MobilityQa.Actor("driver",true,false,1);
        MobilityQa.Actor[] current={admin};
        List<Map<String,Object>> limited=new ArrayList<>();
        for (int i=0;i<200;i++) {
            Map<String,Object> row=MobilityRepositoryQaTest.row("accepted",true);
            row.put("id","new-"+i); limited.add(row);
        }
        Map<String,Object> old=MobilityRepositoryQaTest.detail("accepted",true);
        old.put("id","old");
        int[] detailStatus={200},detailCalls={0};
        boolean[] failList={false};
        MobilityRepositoryQa.Transport wire=(method,path,body)->{
            if (path.equals("/api/operator/requests")) {
                if (failList[0]) throw new Exception();
                return new MobilityRepositoryQa.Response(200,limited);
            }
            detailCalls[0]++;
            return new MobilityRepositoryQa.Response(detailStatus[0],old);
        };
        MobilityRepositoryQa repo=MobilityRepositoryQa.injected(()->current[0],wire,id->false);
        MobilityOpenQa.Result open=MobilityOpenQa.resolve(()->current[0],repo,"old");
        check(open!=null && open.detail!=null && open.row==null);
        int[] alerts={0},posts={0};
        MobilityEventsQaTest.Store store=new MobilityEventsQaTest.Store();
        MobilityRepositoryQa.Transport feed=(method,path,body)->{
            if (method.equals("POST")) {
                posts[0]++;
                return new MobilityRepositoryQa.Response(posts[0]==1?503:200,Map.of("acknowledged",true));
            }
            return new MobilityRepositoryQa.Response(200,MobilityEventsQaTest.page(
                List.of(MobilityEventsQaTest.event("old-event","old","assigned")),null));
        };
        MobilityEventsQa consumer=MobilityEventsQa.injected("synthetic",()->current[0],feed,store,
            (tag,recipient,booking,kind)->{ alerts[0]++; return "old".equals(booking); });
        check(consumer.poll()==MobilityEventsQa.Outcome.RETRY);
        check(consumer.poll()==MobilityEventsQa.Outcome.PROCESSED && alerts[0]==1 && posts[0]==2);
        failList[0]=true;
        check(MobilityOpenQa.resolve(()->current[0],repo,"old")!=null);
        failList[0]=false;
        detailStatus[0]=403;
        check(MobilityOpenQa.resolve(()->current[0],repo,"old")==null);
        detailStatus[0]=404;
        check(MobilityOpenQa.resolve(()->current[0],repo,"old")==null);
        detailStatus[0]=200;
        current[0]=driver;
        int calls=detailCalls[0];
        check(MobilityOpenQa.resolve(()->current[0],repo,"old")==null && detailCalls[0]==calls);
        check(MobilityOpenQa.resolve(()->current[0],repo,"new-0")!=null && detailCalls[0]==calls);
        limited.get(0).put("assignedDriverId","other");
        check(MobilityOpenQa.resolve(()->current[0],repo,"new-0")==null && detailCalls[0]==calls);
        current[0]=admin;
        MobilityRepositoryQa switched=MobilityRepositoryQa.injected(()->current[0],(method,path,body)->{
            current[0]=driver;
            return new MobilityRepositoryQa.Response(200,old);
        },id->false);
        check(MobilityOpenQa.resolve(()->current[0],switched,"old")==null);
        System.out.println("MobilityOpenQaTest: "+checks+" checks passed");
    }
}
