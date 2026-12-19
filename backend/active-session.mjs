// Extend only the exact refresh grant used by an authenticated foreground session.
// Recheck revocation, expiry and account status in the same D1 transaction as issuance.
export async function issueActiveAccess(db,refreshHash,staffId,accessHash,expires){
 const eligible=`token_hash=? AND staff_id=? AND revoked_at IS NULL AND expires_at>unixepoch()
   AND EXISTS(SELECT 1 FROM staff_users u JOIN staff_contacts c ON c.staff_id=u.id
      WHERE u.id=staff_refresh_tokens.staff_id AND u.status='approved' AND c.email_verified_at IS NOT NULL)`;
 const [access]=await db.batch([
  db.prepare("INSERT INTO staff_sessions(token_hash,staff_id,expires_at) SELECT ?,staff_id,? FROM staff_refresh_tokens WHERE "+eligible)
   .bind(accessHash,expires,refreshHash,staffId),
  db.prepare("UPDATE staff_refresh_tokens SET expires_at=unixepoch()+2592000 WHERE "+eligible+" AND expires_at<unixepoch()+2505600")
   .bind(refreshHash,staffId)
 ]);
 return access?.meta?.changes===1;
}
