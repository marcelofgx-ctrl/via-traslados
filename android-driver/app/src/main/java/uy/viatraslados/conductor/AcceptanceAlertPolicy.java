package uy.viatraslados.conductor;
final class AcceptanceAlertPolicy {
 static boolean eligible(String actor,String assigned,String status,String id){
  return actor!=null&&!actor.isEmpty()&&actor.equals(assigned)&&"accepted".equals(status)&&id!=null&&!id.isEmpty();
 }
 static String key(String actor,String id){return RequestAlertQueue.key(actor,"accepted_"+id);}
}
