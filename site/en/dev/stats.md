# Statistics

<script setup>
import Stats from '../../.vitepress/theme/Stats.vue'
</script>

<Stats />

## Where the numbers come from

RVC **sends nothing to the developer**: the app contains no analytics or telemetry counters. For a VPN client, this is a matter of privacy and stealth — any developer-owned statistics server would expose users.

All figures come from public GitHub Releases download counters:

- **APK downloads** — total downloads for each release asset, both from the release page and via in-app updates.
- **Update checks** — total downloads of `update.json`. A single device may fetch it multiple times on launch, manual checks, or background checks. This counter reflects requests to the file, not unique devices.

GitHub stores only cumulative totals. Once a day, the Stats workflow saves a snapshot to the `stats` branch (`stats.json`), and this page computes daily deltas from those snapshots.
