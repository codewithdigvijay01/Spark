// Firebase Admin validates the issuing project and token expiration. Operators
// with Firebase Auth read permission can additionally reject revoked sessions.
export function firebaseIdentity(auth,{checkRevoked=false}={}) {
  return async token=>{
    const claims=await auth.verifyIdToken(token,checkRevoked)
    const provider=claims.firebase?.sign_in_provider
    if(typeof provider==='string' && provider && provider!=='anonymous' &&
      typeof claims.uid==='string' && claims.uid.length>0 && claims.uid.length<=128) return claims.uid
    return undefined
  }
}
