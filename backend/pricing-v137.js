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
 // An explicitly verified special fare takes precedence over the generic minimum.
 const suggested=verifiedSpecialFare===null?round10(Math.max(p.minTargetUyu,raw)):verifiedSpecialFare;
 const minimum=Math.min(suggested,round10(Math.max(p.minFloorUyu,suggested*p.lowFactorBps/10000)));
 return {minimum,suggested,maximum:Math.max(suggested,round10(suggested*p.highFactorBps/10000)),base,distance,time,raw,minimumApplied:verifiedSpecialFare===null&&raw<p.minTargetUyu,specialFare:verifiedSpecialFare,currency:'UYU'};
}
// Rules are opt-in and use verified geographic endpoints, never substrings of addresses.
// Coordinates and radii must be explicitly configured; absence/ambiguity falls back to ordinary pricing.
const verifiedPoint=v=>!!v&&v.verified===true&&Number.isFinite(v.lat)&&v.lat>=-36&&v.lat<=-30&&Number.isFinite(v.lon)&&v.lon>=-59&&v.lon<=-52;
const region=v=>!!v&&Number.isFinite(v.lat)&&v.lat>=-36&&v.lat<=-30&&Number.isFinite(v.lon)&&v.lon>=-59&&v.lon<=-52&&Number.isSafeInteger(v.radiusM)&&v.radiusM>=25&&v.radiusM<=50000;
const inside=(p,r)=>{const rad=Math.PI/180,dlat=(r.lat-p.lat)*rad,dlon=(r.lon-p.lon)*rad;const h=Math.sin(dlat/2)**2+Math.cos(p.lat*rad)*Math.cos(r.lat*rad)*Math.sin(dlon/2)**2;return 12742000*Math.asin(Math.sqrt(Math.min(1,h)))<=r.radiusM;};
export function validRouteRules(rules){
 if(!Array.isArray(rules)||rules.length>50)return false;
 const ids=new Set();
 for(const r of rules){
  if(!r||typeof r.id!=='string'||!/^[-a-zA-Z0-9_]{1,40}$/.test(r.id)||ids.has(r.id)||typeof r.enabled!=='boolean'||typeof r.bidirectional!=='boolean'||!region(r.origin)||!region(r.destination)||!Number.isSafeInteger(r.fareUyu)||r.fareUyu<1||r.fareUyu>10000000)return false;
  ids.add(r.id);
 }
 return true;
}
export function matchVerifiedRoute(rules,origin,destination){
 if(!validRouteRules(rules))throw Error('INVALID_ROUTE_RULES');
 if(!verifiedPoint(origin)||!verifiedPoint(destination))return null;
 const matches=rules.filter(r=>r.enabled&&((inside(origin,r.origin)&&inside(destination,r.destination))||(r.bidirectional&&inside(origin,r.destination)&&inside(destination,r.origin))));
 return matches.length===1?{id:matches[0].id,fareUyu:matches[0].fareUyu}:null;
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
