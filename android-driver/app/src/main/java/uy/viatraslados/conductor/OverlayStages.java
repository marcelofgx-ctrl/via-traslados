package uy.viatraslados.conductor;
/** Three discrete heights, independent of screen density and view hierarchy. */
final class OverlayStages {
 static final int PEEK=0, SUMMARY=1, FULL=2;
 static int next(int stage,int action){
  if(action==OverlayGesture.EXPAND)return Math.min(FULL,stage+1);
  if(action==OverlayGesture.COLLAPSE)return Math.max(PEEK,stage-1);
  if(action==OverlayGesture.TOGGLE)return stage==FULL?PEEK:stage+1;
  return stage;
 }
 static int maxHeight(int usable,int stage){return Math.max(1,Math.min(usable,stage==FULL?(int)(usable*.82):stage==SUMMARY?(int)(usable*.55):usable));}
}
