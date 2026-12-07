# send-announcement-push

Sends a push notification to passengers whenever a driver publishes an announcement
(a new row in `public.announcements`).

- Route announcement → FCM topic `route_<route_id>`
- General announcement (no route) → FCM topic `announcements_all`

The Android app subscribes to these topics (see `NotificationRepository`).

## Setup (once)

1. Firebase console → Project settings → Service accounts → **Generate new private key**.
   Keep the JSON file out of Git.
2. Set the secrets (PowerShell, from the repo root):

   ```powershell
   npx supabase secrets set FIREBASE_SERVICE_ACCOUNT="$(Get-Content path\to\service-account.json -Raw)"
   npx supabase secrets set ANNOUNCEMENT_WEBHOOK_SECRET=<any-long-random-string>
   ```

3. Deploy the function:

   ```powershell
   npx supabase functions deploy send-announcement-push
   ```

   `supabase/config.toml` sets `verify_jwt = false` for this function; it is protected by
   the `x-webhook-secret` header instead.

4. Supabase Dashboard → Database → Webhooks → **Create a new hook**:
   - Table: `public.announcements`, Events: **Insert**
   - Type: **Supabase Edge Functions**, function `send-announcement-push`, method POST
   - HTTP header: `x-webhook-secret` = the same value as `ANNOUNCEMENT_WEBHOOK_SECRET`

## Test

Insert an announcement (or publish one from the driver app) and check
Dashboard → Edge Functions → send-announcement-push → Logs. A passenger phone that saved
that route should get the notification, and tapping it opens the announcement.
