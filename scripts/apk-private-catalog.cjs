'use strict';
const assert = require('node:assert/strict');
const {packageInfo} = require('./apk-release-contract.cjs');
const origin = 'https://via-traslados-apk-v129.marcelof-gx.workers.dev/';

// A single SQL statement publishes the whole pair and its founder selector.
// The caller supplies a raw snapshot taken before staging the private origin.
function registration({activeRaw, previousOfferRaw, candidate, recovery, apiFromCodes, verifiedOrigin, testedPreviousCode}) {
  const active = JSON.parse(activeRaw);
  const c = packageInfo(candidate), r = packageInfo(recovery);
  assert(active && Number.isSafeInteger(active.code) && active.code < c.code && /^[a-f0-9]{64}$/.test(active.sha256));
  assert(c.private && r.private && candidate.private === true && recovery.private === true);
  assert(!c.version.endsWith('-rollback') && r.version.endsWith('-rollback'));
  assert(r.code === c.code+1 && r.name === c.name.replace('.apk','-recovery'+r.code+'.apk'));
  const tested = testedPreviousCode ?? active.code;
  assert(Number.isSafeInteger(tested) && tested >= active.code && tested < c.code,'Invalid tested source');
  assert(Array.isArray(apiFromCodes) && apiFromCodes.length===1 && apiFromCodes[0]===tested,'Only the verified upgrade source may receive this offer');
  assert(tested >= 4166,'Unsupported update protocol');
  assert(previousOfferRaw === null || typeof previousOfferRaw === 'string');
  const values = [candidate,recovery].map(p=>{
    const evidence=verifiedOrigin[p.name];
    assert(evidence && evidence.sha256===p.sha256 && evidence.bytes===p.bytes && evidence.private===true,'Verified private origin required');
    assert(Number.isSafeInteger(p.builtAt) && p.builtAt>0 && p.builtAt<=Math.floor(Date.now()/1000)+300);
    assert(typeof p.notes==='string' && p.notes.length<=800);
    return JSON.stringify({version:p.version,code:p.code,url:origin+p.name,sha256:p.sha256,bytes:p.bytes,builtAt:p.builtAt,notes:p.notes});
  });
  const next=JSON.stringify({channel:'founder',activeCode:active.code,activeSha256:active.sha256,code:c.code,sha256:c.sha256,from:[...new Set([...apiFromCodes,c.code])].sort((a,b)=>a-b)});
  const selector='driver_app_founder_offer';
  const entries=[['driver_app_candidate:'+c.code,values[0]],['driver_app_candidate:'+r.code,values[1]],[selector,next]];
  const sql=`WITH desired(k,v) AS (VALUES(?,?),(?,?),(?,?)),
    allowed AS MATERIALIZED (
      SELECT 1 WHERE (SELECT setting_value FROM service_settings WHERE setting_key='driver_app_active')=?
      AND ((SELECT setting_value FROM service_settings WHERE setting_key=?) IS ?
        OR (SELECT setting_value FROM service_settings WHERE setting_key=?)=?)
      AND NOT EXISTS(SELECT 1 FROM service_settings s JOIN desired d ON s.setting_key=d.k
        WHERE d.k<>? AND s.setting_value<>d.v)
      AND NOT EXISTS(SELECT 1 FROM service_settings WHERE setting_key IN (?,?)
        AND (json_extract(setting_value,'$.sha256') IS NOT CASE setting_key WHEN ? THEN ? ELSE ? END
          OR json_extract(setting_value,'$.url') IS NOT CASE setting_key WHEN ? THEN ? ELSE ? END))
      AND NOT EXISTS(SELECT 1 FROM service_settings WHERE
        (setting_key GLOB 'driver_app_candidate:*' OR setting_key GLOB 'driver_app_release:*')
        AND CAST(json_extract(setting_value,'$.code') AS INTEGER)>?)
    )
    INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by)
    SELECT k,v,unixepoch(),'system' FROM desired WHERE EXISTS(SELECT 1 FROM allowed)
    ON CONFLICT(setting_key) DO UPDATE SET setting_value=excluded.setting_value,
      updated_at=excluded.updated_at,updated_by=excluded.updated_by
    WHERE service_settings.setting_key=? AND service_settings.setting_value<>excluded.setting_value`;
  const releaseKey='driver_app_release:'+c.code;
  return {sql, params:[...entries.flat(),activeRaw,selector,previousOfferRaw,selector,next,selector,
    releaseKey,'driver_app_release:'+r.code,releaseKey,c.sha256,r.sha256,releaseKey,origin+c.name,origin+r.name,r.code,selector],entries};
}
module.exports = registration;
