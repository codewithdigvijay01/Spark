const crypto = require("node:crypto");
const { initializeApp } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { onRequest } = require("firebase-functions/v2/https");
const { onSchedule } = require("firebase-functions/v2/scheduler");
const { setGlobalOptions } = require("firebase-functions/v2");

setGlobalOptions({
  region: "us-central1",
  maxInstances: 10,
  secrets: ["GOOGLE_OAUTH_CLIENT_ID", "GOOGLE_OAUTH_CLIENT_SECRET", "TOKEN_ENCRYPTION_KEY"]
});

const app = initializeApp();
const FIRESTORE_DATABASE_ID = "ai-studio-android-sparkai-3f05375d-7bba-42ba-9326-70de5c901745";
const db = getFirestore(app, FIRESTORE_DATABASE_ID);
const { eligible } = require("./navigation.cjs");

async function requireFeature(uid, feature) {
  let granted;
  try {
    granted = await eligible(db, uid, feature);
  } catch {
    throw Object.assign(new Error("Could not confirm access. Try again."), {httpStatus:503, code:"ACCESS_UNAVAILABLE"});
  }
  if (!granted) {
    throw Object.assign(new Error("This feature is unavailable for this account."), {httpStatus:403, code:"ACCESS_RESTRICTED"});
  }
}

const TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token";
const REVOKE_ENDPOINT = "https://oauth2.googleapis.com/revoke";
const USERINFO_ENDPOINT = "https://www.googleapis.com/oauth2/v2/userinfo";
const GMAIL_API_BASE = "https://gmail.googleapis.com/gmail/v1/users/me";
const CALENDAR_API_BASE = "https://www.googleapis.com/calendar/v3/calendars/primary";

const ALLOWED_REDIRECT_URIS = new Set([
  "https://gen-lang-client-0432929933.web.app/oauth/callback"
]);

function deriveAesKey() {
  const raw = (process.env.TOKEN_ENCRYPTION_KEY || "").trim();
  if (!raw) {
    throw new Error("SERVER_MISCONFIGURED: TOKEN_ENCRYPTION_KEY secret is not configured.");
  }
  if (/^[0-9a-fA-F]{64}$/.test(raw)) {
    return Buffer.from(raw, "hex");
  }
  const b64 = Buffer.from(raw, "base64");
  if (b64.length === 32) {
    return b64;
  }
  return crypto.createHash("sha256").update(raw, "utf8").digest();
}

function encryptSecretJson(payloadObj) {
  const key = deriveAesKey();
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv("aes-256-gcm", key, iv);
  const plaintext = Buffer.from(JSON.stringify(payloadObj), "utf8");
  const encrypted = Buffer.concat([cipher.update(plaintext), cipher.final()]);
  const authTag = cipher.getAuthTag();
  return {
    iv: iv.toString("base64"),
    ciphertext: encrypted.toString("base64"),
    authTag: authTag.toString("base64"),
    keyVersion: 1
  };
}

function decryptSecretJson(docData) {
  const key = deriveAesKey();
  const iv = Buffer.from(docData.iv, "base64");
  const ciphertext = Buffer.from(docData.ciphertext, "base64");
  const authTag = Buffer.from(docData.authTag, "base64");
  const decipher = crypto.createDecipheriv("aes-256-gcm", key, iv);
  decipher.setAuthTag(authTag);
  const decrypted = Buffer.concat([decipher.update(ciphertext), decipher.final()]);
  return JSON.parse(decrypted.toString("utf8"));
}

async function requireAuthenticatedUid(req) {
  const authHeader = (req.headers.authorization || "").trim();
  if (!authHeader.startsWith("Bearer ")) {
    const err = new Error("Missing or invalid Firebase ID token.");
    err.httpStatus = 401;
    err.code = "UNAUTHENTICATED";
    throw err;
  }
  const idToken = authHeader.slice(7).trim();
  if (!idToken) {
    const err = new Error("Empty Firebase ID token.");
    err.httpStatus = 401;
    err.code = "UNAUTHENTICATED";
    throw err;
  }
  try {
    const decoded = await getAuth().verifyIdToken(idToken);
    return decoded.uid;
  } catch (e) {
    const err = new Error("Firebase session expired or invalid. Please sign in again.");
    err.httpStatus = 401;
    err.code = "INVALID_FIREBASE_TOKEN";
    throw err;
  }
}

function getOAuthClientCredentials() {
  const clientId = (
    process.env.GOOGLE_OAUTH_CLIENT_ID ||
    "249899226954-dbj6ncs3r6v36kfij6d82c241i5tmm95.apps.googleusercontent.com"
  ).trim();
  const clientSecret = (process.env.GOOGLE_OAUTH_CLIENT_SECRET || "").trim();
  if (!clientSecret) {
    const err = new Error("SERVER_MISCONFIGURED: GOOGLE_OAUTH_CLIENT_SECRET is not configured.");
    err.httpStatus = 500;
    err.code = "SERVER_MISCONFIGURED";
    throw err;
  }
  return { clientId, clientSecret };
}

function sendError(res, status, code, message, extra = {}) {
  res.status(status).json({
    ok: false,
    errorCode: code,
    message,
    ...extra
  });
}

function normalizeScopeList(scopeInput) {
  if (Array.isArray(scopeInput)) {
    return [...new Set(scopeInput.map((s) => String(s).trim()).filter(Boolean))];
  }
  if (typeof scopeInput === "string") {
    return [...new Set(scopeInput.split(/\s+/).map((s) => s.trim()).filter(Boolean))];
  }
  return [];
}

function hasGoogleScope(grantedScopes, suffixOrFull) {
  const targetShort = suffixOrFull.replace("https://www.googleapis.com/auth/", "");
  return grantedScopes.some((s) => {
    const short = String(s).replace("https://www.googleapis.com/auth/", "");
    return short === targetShort || s === suffixOrFull;
  });
}

async function fetchGoogleUserProfile(accessToken) {
  const resp = await fetch(USERINFO_ENDPOINT, {
    method: "GET",
    headers: { Authorization: `Bearer ${accessToken}` }
  });
  if (!resp.ok) {
    return { email: "", name: "", picture: "" };
  }
  const data = await resp.json();
  return {
    email: String(data.email || "").trim(),
    name: String(data.name || data.email || "").trim(),
    picture: String(data.picture || "").trim()
  };
}

async function getValidAccessTokenForUser(uid, integrationId) {
  const tokenRef = db
    .collection("users")
    .doc(uid)
    .collection("private_google_tokens")
    .doc(integrationId);
  const snap = await tokenRef.get();
  if (!snap.exists) {
    const err = new Error(`Google integration '${integrationId}' is not connected.`);
    err.httpStatus = 401;
    err.code = "NOT_CONNECTED";
    throw err;
  }

  const docData = snap.data();
  const tokenPayload = decryptSecretJson(docData);
  const nowMs = Date.now();
  const expiresAtMs = Number(tokenPayload.expiresAtMs || 0);

  if (tokenPayload.accessToken && expiresAtMs > nowMs + 60_000) {
    return {
      accessToken: tokenPayload.accessToken,
      email: docData.email || tokenPayload.email || "",
      grantedScopes: Array.isArray(docData.grantedScopes) ? docData.grantedScopes : []
    };
  }

  if (!tokenPayload.refreshToken) {
    const err = new Error("Google OAuth refresh token unavailable. Please reconnect your account.");
    err.httpStatus = 401;
    err.code = "REAUTH_REQUIRED";
    throw err;
  }

  const { clientId, clientSecret } = getOAuthClientCredentials();
  const params = new URLSearchParams({
    client_id: clientId,
    client_secret: clientSecret,
    refresh_token: tokenPayload.refreshToken,
    grant_type: "refresh_token"
  });

  const refreshResp = await fetch(TOKEN_ENDPOINT, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: params.toString()
  });

  const refreshJson = await refreshResp.json().catch(() => ({}));
  if (!refreshResp.ok || !refreshJson.access_token) {
    const oauthErr = refreshJson.error || "invalid_grant";
    await db
      .collection("users")
      .doc(uid)
      .collection("google_connections")
      .doc(integrationId)
      .set(
        {
          integrationId,
          ownerId: uid,
          connected: false,
          healthStatus: "REAUTH_REQUIRED",
          lastError: `Token refresh failed (${oauthErr})`,
          updatedAt: Date.now()
        },
        { merge: true }
      );
    const err = new Error(`Google session expired (${oauthErr}). Please reconnect your account.`);
    err.httpStatus = 401;
    err.code = "REAUTH_REQUIRED";
    throw err;
  }

  const newAccessToken = refreshJson.access_token;
  const newExpiresInSec = Number(refreshJson.expires_in || 3500);
  const newExpiresAtMs = nowMs + newExpiresInSec * 1000;
  const updatedScopes = refreshJson.scope
    ? normalizeScopeList(refreshJson.scope)
    : Array.isArray(docData.grantedScopes)
      ? docData.grantedScopes
      : [];

  const encrypted = encryptSecretJson({
    accessToken: newAccessToken,
    refreshToken: refreshJson.refresh_token || tokenPayload.refreshToken,
    expiresAtMs: newExpiresAtMs,
    email: docData.email || tokenPayload.email || ""
  });

  await tokenRef.set(
    {
      ...encrypted,
      email: docData.email || tokenPayload.email || "",
      grantedScopes: updatedScopes,
      expiresAtMs: newExpiresAtMs,
      updatedAt: FieldValue.serverTimestamp()
    },
    { merge: true }
  );

  return {
    accessToken: newAccessToken,
    email: docData.email || tokenPayload.email || "",
    grantedScopes: updatedScopes
  };
}

async function callGoogleApiJson(url, accessToken, options = {}) {
  const resp = await fetch(url, {
    ...options,
    headers: {
      Authorization: `Bearer ${accessToken}`,
      ...(options.body ? { "Content-Type": "application/json" } : {}),
      ...(options.headers || {})
    }
  });

  if (resp.status === 204) {
    return {};
  }

  const text = await resp.text();
  let json = {};
  if (text) {
    try {
      json = JSON.parse(text);
    } catch {
      json = { raw: text };
    }
  }

  if (!resp.ok) {
    const apiMessage =
      (json && json.error && (json.error.message || json.error_description)) ||
      `Google API error HTTP ${resp.status}`;
    const err = new Error(apiMessage);
    err.httpStatus = resp.status;
    if (resp.status === 401) {
      err.code = "REAUTH_REQUIRED";
    } else if (resp.status === 403) {
      err.code = "INSUFFICIENT_SCOPE";
    } else if (resp.status === 429) {
      err.code = "RATE_LIMITED";
    } else {
      err.code = `GOOGLE_HTTP_${resp.status}`;
    }
    throw err;
  }

  return json;
}

function encodeRfc2822Email({ to, subject, body, inReplyTo }) {
  const safeSubject = String(subject || "").replace(/[\r\n]+/g, " ").trim();
  const safeTo = String(to || "").replace(/[\r\n]+/g, " ").trim();
  const utf8Subject = `=?UTF-8?B?${Buffer.from(safeSubject, "utf8").toString("base64")}?=`;
  const lines = [
    `To: ${safeTo}`,
    `Subject: ${utf8Subject}`,
    "MIME-Version: 1.0",
    "Content-Type: text/plain; charset=UTF-8",
    "Content-Transfer-Encoding: 8bit"
  ];
  if (inReplyTo) {
    lines.push(`In-Reply-To: ${inReplyTo}`);
  }
  lines.push("", String(body || ""));
  return Buffer.from(lines.join("\r\n"), "utf8").toString("base64url");
}

function extractHeader(headers, name) {
  if (!Array.isArray(headers)) return "";
  const lower = name.toLowerCase();
  const hit = headers.find((h) => String(h.name || "").toLowerCase() === lower);
  return hit ? String(hit.value || "") : "";
}

function decodeBase64UrlText(data) {
  if (!data) return "";
  try {
    return Buffer.from(String(data).replace(/-/g, "+").replace(/_/g, "/"), "base64").toString("utf8");
  } catch {
    return "";
  }
}

function extractPlainBodyFromPayload(payload) {
  if (!payload || payload.filename || payload.body?.attachmentId) return "";
  const mime = String(payload.mimeType || "").split(";")[0].trim().toLowerCase();
  const disposition = extractHeader(payload.headers || [], "Content-Disposition");
  if (/^attachment/i.test(disposition || "")) return "";
  if (mime === "text/plain" && payload.body?.data) return decodeBase64UrlText(payload.body.data);
  for (const part of Array.isArray(payload.parts) ? payload.parts : []) {
    const found = extractPlainBodyFromPayload(part);
    if (found) return found;
  }
  // Gmail provides a snippet when there is no plain text. Never decode a binary
  // attachment or forward HTML as though it were a trusted text message.
  return !mime && payload.body?.data ? decodeBase64UrlText(payload.body.data) : "";
}

function extractAttachmentsFromPayload(payload) {
  const names = [];
  if (!payload || !Array.isArray(payload.parts)) return names;
  for (const part of payload.parts) {
    if (part.filename) {
      names.push(part.filename);
    }
    if (Array.isArray(part.parts)) {
      names.push(...extractAttachmentsFromPayload(part));
    }
  }
  return names;
}

function mapGmailMessageToRecord(msg, accountEmail) {
  const payload = msg.payload || {};
  const headers = payload.headers || [];
  const fromHeader = extractHeader(headers, "From");
  const senderMatch = fromHeader.trim().match(/^(.*?)\s*<([^<>\s]+@[^<>\s]+)>$/);
  const senderEmail = (senderMatch ? senderMatch[2] : fromHeader).trim();
  const senderName = (senderMatch?.[1] || "").trim().replace(/^"(.*)"$/, "$1") || senderEmail || "Sender";
  const toHeader = extractHeader(headers, "To") || accountEmail;
  const subject = extractHeader(headers, "Subject") || "(No subject)";
  const dateHeader = extractHeader(headers, "Date");
  const labelIds = Array.isArray(msg.labelIds) ? msg.labelIds : [];
  const bodyText = extractPlainBodyFromPayload(payload).trim() || String(msg.snippet || "");
  return {
    messageId: String(msg.id || ""),
    threadId: String(msg.threadId || ""),
    accountEmail,
    senderName,
    senderEmail,
    recipientEmail: toHeader,
    subject,
    date: dateHeader,
    snippet: String(msg.snippet || "").trim(),
    bodyText,
    isUnread: labelIds.includes("UNREAD"),
    isImportant: labelIds.includes("IMPORTANT") || labelIds.includes("STARRED"),
    attachmentNames: extractAttachmentsFromPayload(payload),
    timestampEpochMs: Number(msg.internalDate || Date.now())
  };
}

// ---------------------------------------------------------------------------
// 1. POST /googleOAuthExchange
// Exchanges Authorization Code + PKCE code_verifier on server; stores tokens encrypted.
// ---------------------------------------------------------------------------
exports.googleOAuthExchange = onRequest({ cors: true }, async (req, res) => {
  if (req.method !== "POST") {
    return sendError(res, 405, "METHOD_NOT_ALLOWED", "Use POST");
  }
  try {
    const uid = await requireAuthenticatedUid(req);
    await requireFeature(uid, "plugins");
    const { code, codeVerifier, redirectUri, integrationId, requestedScopes } = req.body || {};
    if (!code || !codeVerifier || !integrationId) {
      return sendError(res, 400, "INVALID_ARGUMENT", "Missing code, codeVerifier, or integrationId.");
    }
    if (!ALLOWED_REDIRECT_URIS.has(String(redirectUri || "").trim())) {
      return sendError(res, 400, "INVALID_REDIRECT_URI", "Disallowed OAuth redirectUri.");
    }

    const { clientId, clientSecret } = getOAuthClientCredentials();
    const formParams = new URLSearchParams({
      client_id: clientId,
      client_secret: clientSecret,
      code: String(code),
      code_verifier: String(codeVerifier),
      redirect_uri: String(redirectUri),
      grant_type: "authorization_code"
    });

    const tokenResp = await fetch(TOKEN_ENDPOINT, {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: formParams.toString()
    });
    const tokenJson = await tokenResp.json().catch(() => ({}));
    if (!tokenResp.ok || !tokenJson.access_token) {
      const reason = tokenJson.error_description || tokenJson.error || `HTTP ${tokenResp.status}`;
      return sendError(res, 400, "OAUTH_EXCHANGE_FAILED", `Google token exchange failed: ${reason}`);
    }

    const grantedScopes = normalizeScopeList(tokenJson.scope || requestedScopes);
    const profile = await fetchGoogleUserProfile(tokenJson.access_token);
    if (!profile.email) {
      return sendError(res, 400, "PROFILE_UNAVAILABLE", "Could not verify Google account email.");
    }

    const expiresInSec = Number(tokenJson.expires_in || 3500);
    const expiresAtMs = Date.now() + expiresInSec * 1000;

    // Preserve any prior refresh_token if Google omitted it during incremental scope upgrade
    const tokenDocRef = db
      .collection("users")
      .doc(uid)
      .collection("private_google_tokens")
      .doc(String(integrationId));
    const existingSnap = await tokenDocRef.get();
    let existingRefreshToken = "";
    if (existingSnap.exists) {
      try {
        existingRefreshToken = decryptSecretJson(existingSnap.data()).refreshToken || "";
      } catch {
        existingRefreshToken = "";
      }
    }

    const encrypted = encryptSecretJson({
      accessToken: tokenJson.access_token,
      refreshToken: tokenJson.refresh_token || existingRefreshToken,
      expiresAtMs,
      email: profile.email
    });

    await tokenDocRef.set({
      ...encrypted,
      integrationId: String(integrationId),
      ownerId: uid,
      email: profile.email,
      displayName: profile.name || profile.email,
      grantedScopes,
      expiresAtMs,
      updatedAt: FieldValue.serverTimestamp()
    });

    const nowMs = Date.now();
    await db
      .collection("users")
      .doc(uid)
      .collection("google_connections")
      .doc(String(integrationId))
      .set({
        integrationId: String(integrationId),
        ownerId: uid,
        email: profile.email,
        displayName: profile.name || profile.email,
        grantedScopes,
        connected: true,
        healthStatus: "CONNECTED",
        updatedAt: nowMs
      });

    return res.status(200).json({
      ok: true,
      integrationId: String(integrationId),
      email: profile.email,
      displayName: profile.name || profile.email,
      grantedScopes,
      expiresAtMs
    });
  } catch (err) {
    return sendError(
      res,
      err.httpStatus || 500,
      err.code || "INTERNAL_ERROR",
      err.message || "Unexpected server error during OAuth exchange."
    );
  }
});

// ---------------------------------------------------------------------------
// 2. POST /googleOAuthDisconnect
// Revokes token with Google and deletes encrypted server token copy + status.
// ---------------------------------------------------------------------------
exports.googleOAuthDisconnect = onRequest({ cors: true }, async (req, res) => {
  if (req.method !== "POST") {
    return sendError(res, 405, "METHOD_NOT_ALLOWED", "Use POST");
  }
  try {
    const uid = await requireAuthenticatedUid(req);
    const { integrationId } = req.body || {};
    if (!integrationId) {
      return sendError(res, 400, "INVALID_ARGUMENT", "Missing integrationId.");
    }

    const tokenRef = db
      .collection("users")
      .doc(uid)
      .collection("private_google_tokens")
      .doc(String(integrationId));
    const snap = await tokenRef.get();
    if (snap.exists) {
      try {
        const secrets = decryptSecretJson(snap.data());
        const tokenToRevoke = secrets.refreshToken || secrets.accessToken;
        if (tokenToRevoke) {
          await fetch(`${REVOKE_ENDPOINT}?token=${encodeURIComponent(tokenToRevoke)}`, {
            method: "POST",
            headers: { "Content-Type": "application/x-www-form-urlencoded" }
          }).catch(() => {});
        }
      } catch {
        // Proceed with deleting local token doc even if decryption fails
      }
      await tokenRef.delete();
    }

    await db
      .collection("users")
      .doc(uid)
      .collection("google_connections")
      .doc(String(integrationId))
      .delete()
      .catch(() => {});

    return res.status(200).json({ ok: true, integrationId: String(integrationId) });
  } catch (err) {
    return sendError(
      res,
      err.httpStatus || 500,
      err.code || "INTERNAL_ERROR",
      err.message || "Failed to disconnect Google account."
    );
  }
});

// ---------------------------------------------------------------------------
// 3. POST /googleConnectionStatus
// Returns connected non-secret metadata for the user's Google plugins.
// ---------------------------------------------------------------------------
exports.googleConnectionStatus = onRequest({ cors: true }, async (req, res) => {
  if (req.method !== "POST") {
    return sendError(res, 405, "METHOD_NOT_ALLOWED", "Use POST");
  }
  try {
    const uid = await requireAuthenticatedUid(req);
    await requireFeature(uid, "plugins");
    const snap = await db.collection("users").doc(uid).collection("google_connections").get();
    const connections = snap.docs.map((d) => d.data());
    return res.status(200).json({ ok: true, connections });
  } catch (err) {
    return sendError(
      res,
      err.httpStatus || 500,
      err.code || "INTERNAL_ERROR",
      err.message || "Failed to load Google connection status."
    );
  }
});

// ---------------------------------------------------------------------------
// 4. POST /googleGmailProxy
// Executes real Gmail API calls server-side with automatic token refresh.
// ---------------------------------------------------------------------------
exports.googleGmailProxy = onRequest({ cors: true }, async (req, res) => {
  if (req.method !== "POST") {
    return sendError(res, 405, "METHOD_NOT_ALLOWED", "Use POST");
  }
  try {
    const uid = await requireAuthenticatedUid(req);
    await requireFeature(uid, "plugins");
    const { action, integrationId = "google_gmail", params = {} } = req.body || {};
    const { accessToken, email, grantedScopes } = await getValidAccessTokenForUser(
      uid,
      String(integrationId)
    );

    if (action === "summarizeInbox" || action === "searchMessages") {
      if (!hasGoogleScope(grantedScopes, "gmail.readonly")) {
        return sendError(
          res,
          403,
          "INSUFFICIENT_SCOPE",
          "Gmail read permission (gmail.readonly) is not granted.",
          { missingScope: "https://www.googleapis.com/auth/gmail.readonly" }
        );
      }
      const query = String(params.query || (action === "summarizeInbox" ? "in:inbox" : "")).trim();
      const maxResults = Math.min(Math.max(Number(params.maxResults || 5), 1), 15);
      const listUrl =
        `${GMAIL_API_BASE}/messages?maxResults=${maxResults}` +
        (query ? `&q=${encodeURIComponent(query)}` : "");
      const listJson = await callGoogleApiJson(listUrl, accessToken);
      const ids = Array.isArray(listJson.messages) ? listJson.messages : [];
      const records = [];
      for (const item of ids.slice(0, maxResults)) {
        const msgJson = await callGoogleApiJson(
          `${GMAIL_API_BASE}/messages/${encodeURIComponent(item.id)}?format=full`,
          accessToken
        );
        records.push(mapGmailMessageToRecord(msgJson, email));
      }
      return res.status(200).json({ ok: true, accountEmail: email, messages: records });
    }

    if (action === "readMessage") {
      if (!hasGoogleScope(grantedScopes, "gmail.readonly")) {
        return sendError(
          res,
          403,
          "INSUFFICIENT_SCOPE",
          "Gmail read permission (gmail.readonly) is not granted.",
          { missingScope: "https://www.googleapis.com/auth/gmail.readonly" }
        );
      }
      let messageId = String(params.messageId || "").trim();
      if (!messageId && params.query) {
        const listJson = await callGoogleApiJson(
          `${GMAIL_API_BASE}/messages?maxResults=1&q=${encodeURIComponent(String(params.query))}`,
          accessToken
        );
        messageId = listJson.messages && listJson.messages[0] ? listJson.messages[0].id : "";
      }
      if (!messageId) {
        return sendError(res, 404, "MESSAGE_NOT_FOUND", "No matching Gmail message was found.");
      }
      const msgJson = await callGoogleApiJson(
        `${GMAIL_API_BASE}/messages/${encodeURIComponent(messageId)}?format=full`,
        accessToken
      );
      return res.status(200).json({
        ok: true,
        accountEmail: email,
        message: mapGmailMessageToRecord(msgJson, email)
      });
    }

    if (action === "createDraft") {
      if (!hasGoogleScope(grantedScopes, "gmail.compose")) {
        return sendError(
          res,
          403,
          "INSUFFICIENT_SCOPE",
          "Gmail compose permission (gmail.compose) is required to create drafts.",
          { missingScope: "https://www.googleapis.com/auth/gmail.compose" }
        );
      }
      const recipient = String(params.recipient || "").trim();
      const subject = String(params.subject || "").trim();
      const body = String(params.body || "").trim();
      const replyToMessageId = params.replyToMessageId ? String(params.replyToMessageId) : undefined;
      if (!recipient) {
        return sendError(res, 400, "INVALID_RECIPIENT", "Recipient email address is required.");
      }

      const raw = encodeRfc2822Email({ to: recipient, subject, body, inReplyTo: replyToMessageId });
      const created = await callGoogleApiJson(`${GMAIL_API_BASE}/drafts`, accessToken, {
        method: "POST",
        body: JSON.stringify({ message: { raw } })
      });
      const draftId = String(created.id || "");
      if (!draftId) {
        return sendError(res, 502, "DRAFT_CREATE_FAILED", "Gmail did not return a draft ID.");
      }

      // Mandatory verification read-back via drafts.get
      const verified = await callGoogleApiJson(
        `${GMAIL_API_BASE}/drafts/${encodeURIComponent(draftId)}?format=full`,
        accessToken
      );
      const messageId = verified && verified.message && verified.message.id ? String(verified.message.id) : "";
      const headers = (verified.message && verified.message.payload && verified.message.payload.headers) || [];

      return res.status(200).json({
        ok: true,
        accountEmail: email,
        draft: {
          draftId: String(verified.id || draftId),
          messageId,
          accountEmail: email,
          recipient: extractHeader(headers, "To") || recipient,
          subject: extractHeader(headers, "Subject") || subject,
          body: extractPlainBodyFromPayload(verified.message && verified.message.payload) || body,
          status: "SAVED_IN_DRAFTS",
          openInGmailUrl: messageId
            ? `https://mail.google.com/mail/u/0/#drafts?compose=${encodeURIComponent(messageId)}`
            : "https://mail.google.com/mail/u/0/#drafts",
          verified: true
        }
      });
    }

    if (action === "getDraft") {
      if (!hasGoogleScope(grantedScopes, "gmail.readonly") && !hasGoogleScope(grantedScopes, "gmail.compose")) {
        return sendError(
          res,
          403,
          "INSUFFICIENT_SCOPE",
          "Gmail read or compose permission is required to view drafts.",
          { missingScope: "https://www.googleapis.com/auth/gmail.compose" }
        );
      }
      let draftId = String(params.draftId || "").trim();
      if (!draftId) {
        const listJson = await callGoogleApiJson(`${GMAIL_API_BASE}/drafts?maxResults=1`, accessToken);
        draftId = listJson.drafts && listJson.drafts[0] ? String(listJson.drafts[0].id) : "";
      }
      if (!draftId) {
        return sendError(res, 404, "DRAFT_NOT_FOUND", "No saved Gmail draft found.");
      }
      const verified = await callGoogleApiJson(
        `${GMAIL_API_BASE}/drafts/${encodeURIComponent(draftId)}?format=full`,
        accessToken
      );
      const messageId = verified && verified.message && verified.message.id ? String(verified.message.id) : "";
      const headers = (verified.message && verified.message.payload && verified.message.payload.headers) || [];
      return res.status(200).json({
        ok: true,
        accountEmail: email,
        draft: {
          draftId: String(verified.id || draftId),
          messageId,
          accountEmail: email,
          recipient: extractHeader(headers, "To"),
          subject: extractHeader(headers, "Subject"),
          body: extractPlainBodyFromPayload(verified.message && verified.message.payload),
          status: "SAVED_IN_DRAFTS",
          openInGmailUrl: messageId
            ? `https://mail.google.com/mail/u/0/#drafts?compose=${encodeURIComponent(messageId)}`
            : "https://mail.google.com/mail/u/0/#drafts",
          verified: true
        }
      });
    }

    if (action === "updateDraft") {
      if (!hasGoogleScope(grantedScopes, "gmail.compose")) {
        return sendError(
          res,
          403,
          "INSUFFICIENT_SCOPE",
          "Gmail compose permission (gmail.compose) is required to update drafts.",
          { missingScope: "https://www.googleapis.com/auth/gmail.compose" }
        );
      }
      const draftId = String(params.draftId || "").trim();
      const recipient = String(params.recipient || "").trim();
      const subject = String(params.subject || "").trim();
      const body = String(params.body || "").trim();
      if (!draftId || !recipient) {
        return sendError(res, 400, "INVALID_ARGUMENT", "draftId and recipient are required.");
      }
      const raw = encodeRfc2822Email({ to: recipient, subject, body });
      await callGoogleApiJson(`${GMAIL_API_BASE}/drafts/${encodeURIComponent(draftId)}`, accessToken, {
        method: "PUT",
        body: JSON.stringify({ id: draftId, message: { raw } })
      });
      const verified = await callGoogleApiJson(
        `${GMAIL_API_BASE}/drafts/${encodeURIComponent(draftId)}?format=full`,
        accessToken
      );
      const messageId = verified && verified.message && verified.message.id ? String(verified.message.id) : "";
      const headers = (verified.message && verified.message.payload && verified.message.payload.headers) || [];
      return res.status(200).json({
        ok: true,
        accountEmail: email,
        draft: {
          draftId: String(verified.id || draftId),
          messageId,
          accountEmail: email,
          recipient: extractHeader(headers, "To") || recipient,
          subject: extractHeader(headers, "Subject") || subject,
          body: extractPlainBodyFromPayload(verified.message && verified.message.payload) || body,
          status: "SAVED_IN_DRAFTS",
          openInGmailUrl: messageId
            ? `https://mail.google.com/mail/u/0/#drafts?compose=${encodeURIComponent(messageId)}`
            : "https://mail.google.com/mail/u/0/#drafts",
          verified: true
        }
      });
    }

    if (action === "sendDraftOrEmail") {
      if (!hasGoogleScope(grantedScopes, "gmail.send")) {
        return sendError(
          res,
          403,
          "INSUFFICIENT_SCOPE",
          "Send email permission (gmail.send) is disabled by default. Enable 'Send emails' in Gmail permissions to send.",
          { missingScope: "https://www.googleapis.com/auth/gmail.send" }
        );
      }
      const draftId = String(params.draftId || "").trim();
      if (draftId) {
        const sent = await callGoogleApiJson(`${GMAIL_API_BASE}/drafts/send`, accessToken, {
          method: "POST",
          body: JSON.stringify({ id: draftId })
        });
        return res.status(200).json({
          ok: true,
          accountEmail: email,
          sentMessageId: String(sent.id || ""),
          threadId: String(sent.threadId || ""),
          draftId
        });
      }
      const recipient = String(params.recipient || "").trim();
      const subject = String(params.subject || "").trim();
      const body = String(params.body || "").trim();
      if (!recipient) {
        return sendError(res, 400, "INVALID_RECIPIENT", "Recipient email address or draftId is required.");
      }
      const raw = encodeRfc2822Email({ to: recipient, subject, body });
      const sent = await callGoogleApiJson(`${GMAIL_API_BASE}/messages/send`, accessToken, {
        method: "POST",
        body: JSON.stringify({ raw })
      });
      return res.status(200).json({
        ok: true,
        accountEmail: email,
        sentMessageId: String(sent.id || ""),
        threadId: String(sent.threadId || "")
      });
    }

    if (action === "deleteDraft") {
      if (!hasGoogleScope(grantedScopes, "gmail.compose")) {
        return sendError(
          res,
          403,
          "INSUFFICIENT_SCOPE",
          "Gmail compose permission is required to delete drafts.",
          { missingScope: "https://www.googleapis.com/auth/gmail.compose" }
        );
      }
      const draftId = String(params.draftId || "").trim();
      if (!draftId) {
        return sendError(res, 400, "INVALID_ARGUMENT", "draftId is required.");
      }
      await callGoogleApiJson(`${GMAIL_API_BASE}/drafts/${encodeURIComponent(draftId)}`, accessToken, {
        method: "DELETE"
      });
      return res.status(200).json({ ok: true, accountEmail: email, draftId });
    }

    if (action === "deleteMessage") {
      if (!hasGoogleScope(grantedScopes, "gmail.modify")) {
        return sendError(
          res,
          403,
          "INSUFFICIENT_SCOPE",
          "Gmail modify permission is required to move messages to Trash.",
          { missingScope: "https://www.googleapis.com/auth/gmail.modify" }
        );
      }
      const messageId = String(params.messageId || "").trim();
      if (!messageId) {
        return sendError(res, 400, "INVALID_ARGUMENT", "messageId is required.");
      }
      await callGoogleApiJson(
        `${GMAIL_API_BASE}/messages/${encodeURIComponent(messageId)}/trash`,
        accessToken,
        { method: "POST" }
      );
      return res.status(200).json({ ok: true, accountEmail: email, messageId });
    }

    return sendError(res, 400, "UNSUPPORTED_ACTION", `Unsupported Gmail action: ${action}`);
  } catch (err) {
    return sendError(
      res,
      err.httpStatus || 500,
      err.code || "GMAIL_PROXY_ERROR",
      err.message || "Gmail API request failed."
    );
  }
});

// ---------------------------------------------------------------------------
// 5. POST /googleCalendarProxy
// Executes real Google Calendar v3 API calls server-side.
// ---------------------------------------------------------------------------
exports.googleCalendarProxy = onRequest({ cors: true }, async (req, res) => {
  if (req.method !== "POST") {
    return sendError(res, 405, "METHOD_NOT_ALLOWED", "Use POST");
  }
  try {
    const uid = await requireAuthenticatedUid(req);
    await requireFeature(uid, "plugins");
    const { action, integrationId = "google_calendar", params = {} } = req.body || {};
    const { accessToken, email, grantedScopes } = await getValidAccessTokenForUser(
      uid,
      String(integrationId)
    );

    if (action === "listEvents" || action === "searchEvents") {
      if (!hasGoogleScope(grantedScopes, "calendar.readonly") && !hasGoogleScope(grantedScopes, "calendar.events")) {
        return sendError(
          res,
          403,
          "INSUFFICIENT_SCOPE",
          "Google Calendar permission is required to view events.",
          { missingScope: "https://www.googleapis.com/auth/calendar.events" }
        );
      }
      const timeMin = params.timeMinIso || new Date().toISOString();
      const timeMax = params.timeMaxIso || "";
      const query = params.query ? String(params.query).trim() : "";
      const maxResults = Math.min(Math.max(Number(params.maxResults || 10), 1), 25);
      const url =
        `${CALENDAR_API_BASE}/events?singleEvents=true&orderBy=startTime` +
        `&timeMin=${encodeURIComponent(timeMin)}` +
        `&maxResults=${maxResults}` +
        (timeMax ? `&timeMax=${encodeURIComponent(timeMax)}` : "") +
        (query ? `&q=${encodeURIComponent(query)}` : "");

      const data = await callGoogleApiJson(url, accessToken);
      const events = (Array.isArray(data.items) ? data.items : []).map((ev) => {
        const startStr = (ev.start && (ev.start.dateTime || ev.start.date)) || "";
        const endStr = (ev.end && (ev.end.dateTime || ev.end.date)) || "";
        const startMs = startStr ? Date.parse(startStr) : Date.now();
        const endMs = endStr ? Date.parse(endStr) : startMs + 30 * 60_000;
        return {
          eventId: String(ev.id || ""),
          accountEmail: email,
          title: String(ev.summary || "(Untitled event)"),
          description: String(ev.description || ""),
          startEpochMs: Number.isFinite(startMs) ? startMs : Date.now(),
          endEpochMs: Number.isFinite(endMs) ? endMs : Date.now() + 30 * 60_000,
          durationMinutes: Math.max(15, Math.round((endMs - startMs) / 60_000)),
          timeZoneId: (ev.start && ev.start.timeZone) || "UTC",
          status: String(ev.status || "confirmed").toUpperCase(),
          calendarWebUrl: String(ev.htmlLink || "https://calendar.google.com/calendar/u/0/r")
        };
      });
      return res.status(200).json({ ok: true, accountEmail: email, events });
    }

    if (action === "createEvent") {
      if (!hasGoogleScope(grantedScopes, "calendar.events")) {
        return sendError(
          res,
          403,
          "INSUFFICIENT_SCOPE",
          "Google Calendar events write permission (calendar.events) is required.",
          { missingScope: "https://www.googleapis.com/auth/calendar.events" }
        );
      }
      const title = String(params.title || "Meeting").trim();
      const startEpochMs = Number(params.startEpochMs || Date.now() + 3600_000);
      const durationMinutes = Number(params.durationMinutes || 45);
      const timeZone = String(params.timeZone || "UTC");
      const endEpochMs = startEpochMs + durationMinutes * 60_000;

      const body = {
        summary: title,
        description: String(params.description || ""),
        start: { dateTime: new Date(startEpochMs).toISOString(), timeZone },
        end: { dateTime: new Date(endEpochMs).toISOString(), timeZone }
      };
      if (Array.isArray(params.attendees) && params.attendees.length > 0) {
        body.attendees = params.attendees.map((a) => ({ email: String(a) }));
      }
      if (params.recurrenceRule) {
        body.recurrence = [String(params.recurrenceRule)];
      }

      const ev = await callGoogleApiJson(`${CALENDAR_API_BASE}/events`, accessToken, {
        method: "POST",
        body: JSON.stringify(body)
      });
      return res.status(200).json({
        ok: true,
        accountEmail: email,
        event: {
          eventId: String(ev.id || ""),
          accountEmail: email,
          title: String(ev.summary || title),
          description: String(ev.description || ""),
          startEpochMs,
          endEpochMs,
          durationMinutes,
          timeZoneId: timeZone,
          status: "CONFIRMED",
          calendarWebUrl: String(ev.htmlLink || "https://calendar.google.com/calendar/u/0/r")
        }
      });
    }

    if (action === "updateEvent") {
      if (!hasGoogleScope(grantedScopes, "calendar.events")) {
        return sendError(
          res,
          403,
          "INSUFFICIENT_SCOPE",
          "Google Calendar events write permission is required.",
          { missingScope: "https://www.googleapis.com/auth/calendar.events" }
        );
      }
      const eventId = String(params.eventId || "").trim();
      if (!eventId) {
        return sendError(res, 400, "INVALID_ARGUMENT", "eventId is required.");
      }
      const patchBody = {};
      if (params.title) patchBody.summary = String(params.title);
      if (params.description) patchBody.description = String(params.description);
      if (params.startEpochMs) {
        const sMs = Number(params.startEpochMs);
        const durMin = Number(params.durationMinutes || 45);
        const tz = String(params.timeZone || "UTC");
        patchBody.start = { dateTime: new Date(sMs).toISOString(), timeZone: tz };
        patchBody.end = { dateTime: new Date(sMs + durMin * 60_000).toISOString(), timeZone: tz };
      }
      const ev = await callGoogleApiJson(
        `${CALENDAR_API_BASE}/events/${encodeURIComponent(eventId)}`,
        accessToken,
        { method: "PATCH", body: JSON.stringify(patchBody) }
      );
      const startStr = (ev.start && (ev.start.dateTime || ev.start.date)) || "";
      const startMs = startStr ? Date.parse(startStr) : Number(params.startEpochMs || Date.now());
      const actualStart = Number.isFinite(startMs) ? startMs : Date.now();
      const endMs = Date.parse(ev.end?.dateTime || ev.end?.date || "");
      const actualEnd = Number.isFinite(endMs) && endMs >= actualStart
        ? endMs : actualStart + Number(params.durationMinutes || 45) * 60_000;
      return res.status(200).json({
        ok: true,
        accountEmail: email,
        event: {
          eventId: String(ev.id || eventId),
          accountEmail: email,
          title: String(ev.summary || params.title || ""),
          description: String(ev.description || ""),
          startEpochMs: actualStart,
          endEpochMs: actualEnd,
          durationMinutes: Math.round((actualEnd - actualStart) / 60_000),
          timeZoneId: (ev.start && ev.start.timeZone) || "UTC",
          status: "CONFIRMED",
          calendarWebUrl: String(ev.htmlLink || "https://calendar.google.com/calendar/u/0/r")
        }
      });
    }

    if (action === "deleteEvent") {
      if (!hasGoogleScope(grantedScopes, "calendar.events")) {
        return sendError(
          res,
          403,
          "INSUFFICIENT_SCOPE",
          "Google Calendar events write permission is required.",
          { missingScope: "https://www.googleapis.com/auth/calendar.events" }
        );
      }
      const eventId = String(params.eventId || "").trim();
      if (!eventId) {
        return sendError(res, 400, "INVALID_ARGUMENT", "eventId is required.");
      }
      await callGoogleApiJson(
        `${CALENDAR_API_BASE}/events/${encodeURIComponent(eventId)}`,
        accessToken,
        { method: "DELETE" }
      );
      return res.status(200).json({ ok: true, accountEmail: email, eventId });
    }

    return sendError(res, 400, "UNSUPPORTED_ACTION", `Unsupported Calendar action: ${action}`);
  } catch (err) {
    return sendError(
      res,
      err.httpStatus || 500,
      err.code || "CALENDAR_PROXY_ERROR",
      err.message || "Google Calendar API request failed."
    );
  }
});

/**
 * Compute next recurrence timestamp in epoch milliseconds for cloud-scheduled tasks.
 */
function readScheduleSpec(value) {
  if (typeof value === "string" && value.trimStart().startsWith("{")) {
    try { return JSON.parse(value); } catch { return {}; }
  }
  return value && typeof value === "object" ? value : { frequency: value };
}

// Android stores a serialized RecurrenceSpec. Calendar dates follow the project's
// time zone. Durations in minutes or hours advance on the absolute time line.
function computeNextRecurringEpochMs(currentMs, recurrenceType, timeZone = "UTC") {
  const spec = readScheduleSpec(recurrenceType);
  const type = String(spec.frequency || "NONE").toUpperCase();
  const base = Number.isFinite(currentMs) ? currentMs : Date.now();
  const end = Number(spec.endDateMillis || 0);
  const accept = (next) => Number.isSafeInteger(next) && next > base && (!end || next <= end) ? next : null;
  const interval = Math.max(1, Math.trunc(Number(spec.intervalValue || 1)));
  const unit = String(spec.intervalUnit || "HOURS").toUpperCase();
  if (type === "CUSTOM_INTERVAL" && !/^DAYS?$/.test(unit)) {
    return accept(base + interval * (/^MINUTES?$/.test(unit) ? 60000 : 3600000));
  }
  const formatter = new Intl.DateTimeFormat("en-US", {
    timeZone: timeZone || "UTC", hourCycle: "h23", year: "numeric", month: "2-digit",
    day: "2-digit", hour: "2-digit", minute: "2-digit", second: "2-digit"
  });
  function offset(ms) {
    const parts = Object.fromEntries(formatter.formatToParts(ms).map(({type, value}) => [type, value]));
    return Date.UTC(+parts.year, parts.month - 1, +parts.day, +parts.hour, +parts.minute, +parts.second) - Math.floor(ms / 1000) * 1000;
  }
  const priorOffset = offset(base);
  const dt = new Date(base + priorOffset);
  if (type === "DAILY" || type === "CUSTOM_INTERVAL" || type === "WEEKLY") {
    dt.setUTCDate(dt.getUTCDate() + (type === "WEEKLY" ? 7 : type === "DAILY" ? 1 : interval));
  } else if (type === "WEEKDAYS" || type === "SELECTED_WEEKDAYS") {
    const days = type === "WEEKDAYS" ? [1,2,3,4,5] : (Array.isArray(spec.daysOfWeek) && spec.daysOfWeek.length
      ? spec.daysOfWeek : [dt.getUTCDay() || 7]);
    let found = false;
    for (let i = 0; i < 7; i++) {
      dt.setUTCDate(dt.getUTCDate() + 1);
      if (days.includes(dt.getUTCDay() || 7)) { found = true; break; }
    }
    if (!found) return null;
  } else if (type === "MONTHLY" || type === "YEARLY") {
    const day = dt.getUTCDate();
    dt.setUTCDate(1);
    dt.setUTCMonth(dt.getUTCMonth() + (type === "MONTHLY" ? 1 : 12));
    const last = new Date(Date.UTC(dt.getUTCFullYear(), dt.getUTCMonth() + 1, 0)).getUTCDate();
    dt.setUTCDate(Math.min(day, last));
  } else return null;
  if (!Number.isFinite(dt.getTime())) return null;
  const candidate = dt.getTime() - priorOffset;
  const corrected = dt.getTime() - offset(candidate);
  // If the requested local time lies in a DST gap, advance by the size of that gap.
  return accept(offset(corrected) === offset(candidate) ? corrected : Math.max(candidate, corrected));
}

/**
 * Cloud worker for due AI / Cloud Schedules.
 * - Runs every 5 minutes in us-central1.
 * - Enforces idempotency via deterministic run key in schedule_execution_history.
 * - Never bypasses requiresUserApprovalBeforeSend: tasks needing explicit user approval
 *   are transitioned to AWAITING_USER_APPROVAL and recorded in users/{uid}/action_approvals.
 * - Logs zero tokens, secrets, or sensitive user content.
 */
exports.runDueCloudSchedules = onSchedule(
  {
    schedule: "every 5 minutes",
    region: "us-central1",
    timeZone: "Etc/UTC"
  },
  async () => {
    const nowMs = Date.now();
    // Existing legacy schedules remain readable. Mirrored Android schedules
    // belong to WorkManager unless the trusted scheduler explicitly owns them.
    const dueTasks = new Map();
    for (const name of ["scheduled_tasks", "scheduledTasks"]) {
      let query = db.collectionGroup(name);
      if (name === "scheduledTasks") query = query.where("executionMode", "==", "CLOUD_WORKER");
      const snapshot = await query.where("executionStatus", "==", "SCHEDULED")
        .where("nextExecutionAt", "<=", nowMs).limit(50).get();
      for (const taskDoc of snapshot.docs) dueTasks.set(taskDoc.ref.path, taskDoc);
    }
    for (const taskDoc of dueTasks.values()) {
      const task = taskDoc.data() || {};
      const taskId = taskDoc.id;
      const userDocRef = taskDoc.ref.parent && taskDoc.ref.parent.parent;
      if (!userDocRef || !/^users\/[^/]+\/scheduled(?:_tasks|Tasks)\/[^/]+$/.test(taskDoc.ref.path) ||
          (task.ownerId && task.ownerId !== userDocRef.id)) {
        continue;
      }

      // Do not start, consume or mutate a disabled account's pending job.
      if (!await eligible(db, userDocRef.id, "schedule").catch(() => false)) continue;
      const scheduledForMs = Number(task.nextExecutionAt || task.scheduledAt || nowMs);
      const idempotencyKey = `cloud_${taskId}_${scheduledForMs}`;
      const historyRef = userDocRef.collection("schedule_execution_history").doc(idempotencyKey);

      try {
        const existingRun = await historyRef.get();
        if (existingRun.exists) {
          continue;
        }

        const requiresApproval = Boolean(task.requiresUserApprovalBeforeSend || readScheduleSpec(task.actionPlan).requiresUserApprovalBeforeSend);
        const approvalStatus = String(task.approvalStatus || "NOT_REQUIRED").toUpperCase();

        if (requiresApproval && approvalStatus !== "FINAL_SEND_APPROVED") {
          const approvalDocId = `sched_approval_${taskId}_${scheduledForMs}`;
          const approvalRef = userDocRef.collection("action_approvals").doc(approvalDocId);

          await db.runTransaction(async (tx) => {
            tx.set(
              approvalRef,
              {
                id: approvalDocId,
                actionType: String(task.taskType || "SCHEDULED_ACTION"),
                title: String(task.title || "Scheduled Task Approval"),
                description: "This scheduled cloud action requires your explicit approval before executing.",
                targetSummary: String(task.description || task.title || ""),
                sourceId: taskId,
                sourceName: String(task.title || "Schedule"),
                status: "PENDING",
                createdAt: nowMs,
                updatedAt: nowMs
              },
              { merge: true }
            );
            tx.update(taskDoc.ref, {
              executionStatus: "AWAITING_USER_APPROVAL",
              approvalStatus: "PENDING_USER_APPROVAL",
              updatedAt: nowMs
            });
            tx.set(historyRef, {
              id: idempotencyKey,
              taskId,
              status: "AWAITING_USER_APPROVAL",
              executionMode: "CLOUD_WORKER",
              summary: "Queued in Action Approval Center awaiting explicit user approval.",
              startedAt: nowMs,
              completedAt: Date.now()
            });
          });
          continue;
        }

        const nextRecurringMs = computeNextRecurringEpochMs(scheduledForMs, task.recurrence || task.recurrenceType, task.timezone);
        const taskUpdates = nextRecurringMs
          ? {
              executionStatus: "SCHEDULED",
              nextExecutionAt: nextRecurringMs,
              updatedAt: nowMs
            }
          : {
              executionStatus: "QUEUED",
              updatedAt: nowMs
            };

        await db.runTransaction(async (tx) => {
          tx.set(historyRef, {
            id: idempotencyKey,
            taskId,
            status: "QUEUED",
            executionMode: "CLOUD_WORKER",
            summary: "Scheduled occurrence queued. Execution has not been confirmed.",
            scheduledForMs,
            queuedAt: nowMs
          });
          tx.update(taskDoc.ref, taskUpdates);
        });
      } catch (err) {
        // Log only non-sensitive metadata (no user content, no tokens)
        console.error("runDueCloudSchedules task dispatch failed", {
          taskId,
          code: err && err.code ? String(err.code) : "UNKNOWN"
        });
      }
    }
  }
);

// ============================================================================
// §6 IMAGE SEARCH SERVICE (POST /searchImages — v1/images/search)
// Zero keys in client app; config-driven providers via process.env + free
// keyless Wikimedia Commons & Openverse providers with SafeSearch & dedupe.
// ============================================================================

const IMAGE_CACHE_TTL_MS = 10 * 60 * 1000;
const imageSearchCache = new Map();
const imageRateLimiter = new Map();

function checkImageRateLimit(key) {
  const now = Date.now();
  const windowMs = 60 * 1000;
  const maxReqs = 30;
  const entry = imageRateLimiter.get(key) || { count: 0, resetAt: now + windowMs };
  if (now > entry.resetAt) {
    entry.count = 0;
    entry.resetAt = now + windowMs;
  }
  entry.count += 1;
  imageRateLimiter.set(key, entry);
  return entry.count <= maxReqs;
}

async function fetchJsonWithTimeout(url, options = {}, timeoutMs = 1800) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const resp = await fetch(url, { ...options, signal: controller.signal });
    if (!resp.ok) return null;
    return await resp.json();
  } catch (_) {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

async function queryBraveImages(q, count) {
  const key = (process.env.BRAVE_SEARCH_API_KEY || "").trim();
  if (!key) return [];
  const url = `https://api.search.brave.com/res/v1/images/search?q=${encodeURIComponent(q)}&count=${count}&safesearch=strict`;
  const data = await fetchJsonWithTimeout(url, { headers: { "X-Subscription-Token": key, Accept: "application/json" } });
  const list = (data && Array.isArray(data.results)) ? data.results : [];
  return list.map((r) => ({
    url: (r.properties && r.properties.url) || r.url || "",
    thumbUrl: (r.thumbnail && r.thumbnail.src) || (r.properties && r.properties.url) || "",
    title: r.title || q,
    sourceUrl: r.url || "",
    domain: r.source || "",
    author: r.source || "",
    licence: "Web source (check rights)",
    width: (r.properties && r.properties.width) || 0,
    height: (r.properties && r.properties.height) || 0,
    provider: "brave"
  }));
}

async function queryUnsplashImages(q, count) {
  const key = (process.env.UNSPLASH_ACCESS_KEY || "").trim();
  if (!key) return [];
  const url = `https://api.unsplash.com/search/photos?query=${encodeURIComponent(q)}&per_page=${count}&content_filter=high`;
  const data = await fetchJsonWithTimeout(url, { headers: { Authorization: `Client-ID ${key}` } });
  const list = (data && Array.isArray(data.results)) ? data.results : [];
  return list.map((r) => ({
    url: (r.urls && (r.urls.regular || r.urls.full)) || "",
    thumbUrl: (r.urls && (r.urls.small || r.urls.thumb)) || "",
    title: r.alt_description || r.description || q,
    sourceUrl: (r.links && r.links.html) || "https://unsplash.com",
    domain: "unsplash.com",
    author: (r.user && r.user.name) || "Unsplash Contributor",
    licence: "Unsplash License",
    width: r.width || 0,
    height: r.height || 0,
    provider: "unsplash"
  }));
}

async function queryPexelsImages(q, count) {
  const key = (process.env.PEXELS_API_KEY || "").trim();
  if (!key) return [];
  const url = `https://api.pexels.com/v1/search?query=${encodeURIComponent(q)}&per_page=${count}`;
  const data = await fetchJsonWithTimeout(url, { headers: { Authorization: key } });
  const list = (data && Array.isArray(data.photos)) ? data.photos : [];
  return list.map((r) => ({
    url: (r.src && (r.src.large2x || r.src.large)) || "",
    thumbUrl: (r.src && (r.src.medium || r.src.small)) || "",
    title: r.alt || q,
    sourceUrl: r.url || "https://pexels.com",
    domain: "pexels.com",
    author: r.photographer || "Pexels Photographer",
    licence: "Pexels License",
    width: r.width || 0,
    height: r.height || 0,
    provider: "pexels"
  }));
}

async function queryWikimediaImages(q, count) {
  const url = `https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrsearch=${encodeURIComponent(q)}&gsrlimit=${Math.min(count * 2, 14)}&prop=imageinfo&iiprop=url|size|extmetadata&iiurlwidth=960&format=json&origin=*`;
  const data = await fetchJsonWithTimeout(url, { headers: { "User-Agent": "SparkAI-ImageService/1.0" } });
  const pages = data && data.query && data.query.pages ? Object.values(data.query.pages) : [];
  return pages.map((p) => {
    const info = Array.isArray(p.imageinfo) ? p.imageinfo[0] : null;
    if (!info) return null;
    const rawUrl = info.thumburl || info.url || "";
    if (!/\.(jpe?g|png|webp)(\?|$)/i.test(rawUrl)) return null;
    const meta = info.extmetadata || {};
    const artist = (meta.Artist && meta.Artist.value ? String(meta.Artist.value).replace(/<[^>]+>/g, "").trim() : "") || "Wikimedia Commons";
    const licence = (meta.LicenseShortName && meta.LicenseShortName.value) || "CC / Public Domain";
    return {
      url: rawUrl,
      thumbUrl: info.thumburl || rawUrl,
      title: String(p.title || q).replace(/^File:/i, "").replace(/\.[^.]+$/, ""),
      sourceUrl: info.descriptionurl || "https://commons.wikimedia.org",
      domain: "commons.wikimedia.org",
      author: artist.slice(0, 80),
      licence,
      width: info.thumbwidth || info.width || 0,
      height: info.thumbheight || info.height || 0,
      provider: "wikimedia"
    };
  }).filter(Boolean);
}

async function queryOpenverseImages(q, count) {
  const url = `https://api.openverse.org/v1/images/?q=${encodeURIComponent(q)}&page_size=${Math.min(count * 2, 12)}&mature=false`;
  const data = await fetchJsonWithTimeout(url, { headers: { "User-Agent": "SparkAI-ImageService/1.0" } });
  const list = (data && Array.isArray(data.results)) ? data.results : [];
  return list.map((r) => ({
    url: r.url || "",
    thumbUrl: r.thumbnail || r.url || "",
    title: r.title || q,
    sourceUrl: r.foreign_landing_url || r.url || "https://openverse.org",
    domain: r.source || "openverse.org",
    author: r.creator || "Openverse Contributor",
    licence: r.license ? `CC ${String(r.license).toUpperCase()}` : "Creative Commons",
    width: r.width || 0,
    height: r.height || 0,
    provider: "openverse"
  }));
}

exports.searchImages = onRequest({ cors: true }, async (req, res) => {
  if (req.method !== "POST" && req.method !== "GET") {
    return sendError(res, 405, "METHOD_NOT_ALLOWED", "Use POST or GET.");
  }

  let clientKey;
  try {
    clientKey = await requireAuthenticatedUid(req);
    await requireFeature(clientKey, "images");
  } catch (err) {
    return sendError(res, err.httpStatus || 503, err.code || "ACCESS_UNAVAILABLE", err.message);
  }
  if (!checkImageRateLimit(clientKey)) {
    return sendError(res, 429, "RATE_LIMITED", "Too many image requests. Try again shortly.");
  }

  const body = req.method === "POST" ? (req.body || {}) : (req.query || {});
  const query = String(body.query || body.q || "").trim().slice(0, 140);
  const count = Math.max(1, Math.min(10, Number(body.count) || 6));
  if (!query) {
    return sendError(res, 400, "INVALID_QUERY", "Missing image search query.");
  }

  const cacheKey = `${query.toLowerCase()}::${count}`;
  const cached = imageSearchCache.get(cacheKey);
  if (cached && cached.expiresAt > Date.now()) {
    return res.status(200).json({ ok: true, cached: true, items: cached.items });
  }

  const settled = await Promise.allSettled([
    queryBraveImages(query, count),
    queryUnsplashImages(query, count),
    queryPexelsImages(query, count),
    queryOpenverseImages(query, count),
    queryWikimediaImages(query, count)
  ]);

  const seenUrls = new Set();
  const merged = [];
  for (const s of settled) {
    if (s.status !== "fulfilled" || !Array.isArray(s.value)) continue;
    for (const item of s.value) {
      if (!item || !item.url || !/^https:\/\//i.test(item.url)) continue;
      const norm = item.url.split("?")[0].toLowerCase();
      if (seenUrls.has(norm)) continue;
      seenUrls.add(norm);
      merged.push(item);
      if (merged.length >= count) break;
    }
    if (merged.length >= count) break;
  }

  imageSearchCache.set(cacheKey, { items: merged, expiresAt: Date.now() + IMAGE_CACHE_TTL_MS });
  return res.status(200).json({ ok: true, cached: false, items: merged });
});


