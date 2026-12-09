// Candidate pricing model; deliberately not wired to production yet.
// All amounts are UYU. A zero-valued optional charge has no effect.
// A special route is selected only by an explicit, verified route rule.
export const proposedPricing=Object.freeze({
 baseUyu:0,perKmUyu:50,perMinuteUyu:0,minTargetUyu:850,minFloorUyu:650,
 lowFactorBps:7500,highFactorBps:15500,returnFactorBps:5000,
 tollUyu:0,parkingUyu:0,waitPerMinuteUyu:0,referralUyu:500
});
const bounds={
 baseUyu:[0,5000],perKmUyu:[0,500],perMinuteUyu:[0,100],
 minTargetUyu:[0,15000],minFloorUyu:[0,15000],lowFactorBps:[5000,10000],highFactorBps:[10000,30000],
 returnFactorBps:[0,10000],tollUyu:[0,10000],parkingUyu:[0,10000],waitPerMinuteUyu:[0,100],referralUyu:[0,15000]
};
export function validPricing(p){
 return !!p&&Object.keys(bounds).every(k=>Number.isSafeInteger(p[k])&&p[k]>=bounds[k][0]&&p[k]<=bounds[k][1])&&p.minFloorUyu<=p.minTargetUyu;
}
const round10=v=>Math.round(v/10)*10;
export function guideForRoute(p,route,verifiedSpecialFare=null){
 if(!validPricing(p))throw Error('INVALID_PRICING');
 if(!route||!Number.isFinite(route.distanceKm)||route.distanceKm<=0||!Number.isFinite(route.durationMinutes)||route.durationMinutes<=0)return null;
 if(verifiedSpecialFare!==null&&(!Number.isSafeInteger(verifiedSpecialFare)||verifiedSpecialFare<1||verifiedSpecialFare>10000000))throw Error('INVALID_SPECIAL_FARE');
 const base=p.baseUyu, distance=route.distanceKm*p.perKmUyu,time=route.durationMinutes*p.perMinuteUyu;
 const raw=verifiedSpecialFare??base+distance+time;
 const suggested=round10(Math.max(p.minTargetUyu,raw));
 return {minimum:round10(Math.max(p.minFloorUyu,suggested*p.lowFactorBps/10000)),suggested,maximum:round10(Math.max(suggested,suggested*p.highFactorBps/10000)),base,distance,time,raw,minimumApplied:raw<p.minTargetUyu,specialFare:verifiedSpecialFare,currency:'UYU'};
}
export function previewQuote(p,request){
 if(!validPricing(p))throw Error('INVALID_PRICING');
 const {outbound,returnRequested=false,returnSelected=false,tollCount=0,parking=false,waitMinutes=0,referral=false}=request;
 if(!Number.isSafeInteger(outbound)||outbound<1||outbound>10000000||!Number.isSafeInteger(tollCount)||tollCount<0||tollCount>50||!Number.isSafeInteger(waitMinutes)||waitMinutes<0||waitMinutes>1440)throw Error('INVALID_QUOTE');
 if(returnSelected&&!returnRequested)throw Error('RETURN_NOT_REQUESTED');
 const returnFare=returnSelected?Math.round(outbound*p.returnFactorBps/10000):0;
 const toll=tollCount*p.tollUyu,park=parking?p.parkingUyu:0,wait=waitMinutes*p.waitPerMinuteUyu;
 const total=outbound+returnFare+toll+park+wait;
 if(total>10000000)throw Error('INVALID_TOTAL');
 return {outbound,returnFare,toll,parking:park,wait,total,referral:referral?p.referralUyu:0};
}
