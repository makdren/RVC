# Push Notifications

RVC does not use Firebase or third-party push services. Announcements (`announce`) are shown on the home screen, not as system notifications. Notifications are shown in two cases:

1. **Subscription expiration.** Less than 3 days remain before `expire` (shown once per day), if the provider sent `notification-subs-expire` or `sub-expire`, or if expiration reminders are enabled in settings.
2. **Push messages.** The `notifications-url: https://…` header specifies an endpoint polled hourly by the background worker, sending the same device headers as a subscription request. The response is a JSON array:

   ```json
   [
     {"id": "2026-10-25-maintenance", "title": "Scheduled maintenance", "body": "Today from 03:00 to 05:00 MSK", "url": "https://t.me/my_channel"}
   ]
   ```

   Each message is displayed once (deduplicated by `id`), with at most five messages per poll. All messages are stored in the "Messages" section (bell icon on the home screen).
