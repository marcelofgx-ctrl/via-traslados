package uy.viatraslados.conductor;
public final class OverlayStagesTest {
 static void eq(int a,int b){if(a!=b)throw new AssertionError(a+" != "+b);}
 public static void main(String[] args){
  eq(OverlayStages.next(0,OverlayGesture.EXPAND),1);eq(OverlayStages.next(1,OverlayGesture.EXPAND),2);
  eq(OverlayStages.next(2,OverlayGesture.EXPAND),2);eq(OverlayStages.next(2,OverlayGesture.COLLAPSE),1);
  eq(OverlayStages.next(1,OverlayGesture.COLLAPSE),0);eq(OverlayStages.next(0,OverlayGesture.COLLAPSE),0);
  eq(OverlayStages.next(2,OverlayGesture.TOGGLE),0);eq(OverlayStages.next(0,OverlayGesture.NONE),0);
  eq(OverlayStages.maxHeight(1000,2),820);eq(OverlayStages.maxHeight(1000,1),550);
  System.out.println("Overlay stages and bounds verified");
 }
}
