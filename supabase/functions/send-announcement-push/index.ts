// Sends an FCM push to passengers when a row is inserted into public.announcements.
//
// Triggered by a Supabase Database Webhook (INSERT on public.announcements).
// Route announcements go to the FCM topic "route_<route_id>", which the Android app
// subscribes to when a passenger saves a route. General announcements (route_id null)
// go to the topic "announcements_all".
//
// Required secrets (set with `npx supabase secrets set ...`):
//   FIREBASE_SERVICE_ACCOUNT     - the Firebase service-account JSON (whole file contents)
//   ANNOUNCEMENT_WEBHOOK_SECRET  - any random string; the webhook must send it in the
//                                  "x-webhook-secret" header
// SUPABASE_URL and SUPABASE_SERVICE_ROLE_KEY are provided by Supabase automatically.

import { createClient } from "jsr:@supabase/supabase-js@2";

interface ServiceAccount {
  project_id: string;
  client_email: string;
  private_key: string;
}

interface AnnouncementRecord {
  id: string;
  route_id: string | null;
  title: string;
  body: string;
}

interface WebhookPayload {
  type: "INSERT" | "UPDATE" | "DELETE";
  table: string;
  schema: string;
  record: AnnouncementRecord | null;
}

const FCM_SCOPE = "https://www.googleapis.com/auth/firebase.messaging";
const GOOGLE_TOKEN_URL = "https://oauth2.googleapis.com/token";
const GENERAL_TOPIC = "announcements_all";

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function base64url(input: ArrayBuffer | string): string {
  const bytes = typeof input === "string" ? new TextEncoder().encode(input) : new Uint8Array(input);
  let binary = "";
  for (const b of bytes) binary += String.fromCharCode(b);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

/** Exchanges the service account for a short-lived Google OAuth token (FCM HTTP v1). */
async function getAccessToken(sa: ServiceAccount): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  const header = base64url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = base64url(JSON.stringify({
    iss: sa.client_email,
    scope: FCM_SCOPE,
    aud: GOOGLE_TOKEN_URL,
    iat: now,
    exp: now + 3600,
  }));

  const pem = sa.private_key.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "");
  const der = Uint8Array.from(atob(pem), (c) => c.charCodeAt(0));
  const key = await crypto.subtle.importKey(
    "pkcs8",
    der,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const signature = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    key,
    new TextEncoder().encode(`${header}.${claims}`),
  );

  const response = await fetch(GOOGLE_TOKEN_URL, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: `${header}.${claims}.${base64url(signature)}`,
    }),
  });
  if (!response.ok) {
    throw new Error(`Google token request failed: ${response.status} ${await response.text()}`);
  }
  const { access_token } = await response.json();
  return access_token as string;
}

async function routeName(routeId: string | null): Promise<string> {
  if (!routeId) return "Umum";
  const url = Deno.env.get("SUPABASE_URL");
  const key = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !key) return "Rute";
  const client = createClient(url, key);
  const { data } = await client.from("routes").select("name").eq("id", routeId).maybeSingle();
  return (data?.name as string | undefined) ?? "Rute";
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);

  const secret = Deno.env.get("ANNOUNCEMENT_WEBHOOK_SECRET");
  if (!secret || req.headers.get("x-webhook-secret") !== secret) {
    return json({ error: "Unauthorized" }, 401);
  }

  let payload: WebhookPayload;
  try {
    payload = await req.json();
  } catch {
    return json({ error: "Invalid JSON" }, 400);
  }
  const record = payload.record;
  if (payload.type !== "INSERT" || payload.table !== "announcements" || !record) {
    return json({ skipped: true });
  }

  const rawServiceAccount = Deno.env.get("FIREBASE_SERVICE_ACCOUNT");
  if (!rawServiceAccount) return json({ error: "FIREBASE_SERVICE_ACCOUNT is not set" }, 500);

  try {
    const serviceAccount = JSON.parse(rawServiceAccount) as ServiceAccount;
    const accessToken = await getAccessToken(serviceAccount);
    const topic = record.route_id ? `route_${record.route_id}` : GENERAL_TOPIC;
    const name = await routeName(record.route_id);

    // Data-only message so the app's PushNotificationService always handles it:
    // it shows the notification, saves it to the inbox and opens the announcement on tap.
    const fcmResponse = await fetch(
      `https://fcm.googleapis.com/v1/projects/${serviceAccount.project_id}/messages:send`,
      {
        method: "POST",
        headers: {
          "Authorization": `Bearer ${accessToken}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          message: {
            topic,
            data: {
              title: `Pengumuman ${name}: ${record.title}`,
              body: record.body,
              target: "ANNOUNCEMENT",
              announcement_id: record.id,
              route_id: record.route_id ?? "",
            },
            android: { priority: "HIGH" },
          },
        }),
      },
    );

    if (!fcmResponse.ok) {
      const detail = await fcmResponse.text();
      console.error("FCM send failed", fcmResponse.status, detail);
      return json({ error: "FCM send failed", status: fcmResponse.status, detail }, 502);
    }
    return json({ sent: true, topic, fcm: await fcmResponse.json() });
  } catch (error) {
    console.error("send-announcement-push failed", error);
    return json({ error: String(error) }, 500);
  }
});
