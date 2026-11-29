package uy.viatraslados.conductor;
public final class AcceptanceAlertPolicyTest {
 static void check(boolean value){if(!value)throw new AssertionError();}
 public static void main(String[] args){
  check(AcceptanceAlertPolicy.eligible("driverA","driverA","accepted","trip1"));
  check(!AcceptanceAlertPolicy.eligible("driverB","driverA","accepted","trip1"));
  check(!AcceptanceAlertPolicy.eligible("admin","driverA","accepted","trip1"));
  check(!AcceptanceAlertPolicy.eligible("driverA","driverA","quoted","trip1"));
  check(!AcceptanceAlertPolicy.eligible("driverA","driverA","confirmed","trip1"));
  check(!AcceptanceAlertPolicy.eligible("driverA","driverA","cancelled","trip1"));
  check(!AcceptanceAlertPolicy.eligible("","", "accepted","trip1"));
  check(!AcceptanceAlertPolicy.key("driverA","trip1").equals(RequestAlertQueue.key("driverA","trip1")));
  check(!AcceptanceAlertPolicy.key("driverA","trip1").equals(AcceptanceAlertPolicy.key("driverB","trip1")));
  System.out.println("AcceptanceAlertPolicy: all checks passed");
 }
}
