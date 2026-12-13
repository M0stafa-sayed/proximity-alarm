# Remote off switch

The app reads `app-status.json` (this repository, `main` branch) when it opens, when its tracking service
starts, and every 6 hours while tracking. Only someone with write access to this repository can change it.

```json
{
  "enabled": true,
  "minVersionCode": 1,
  "message": "Shown to people when the app is switched off."
}
```

| To do this | Change |
|---|---|
| Switch the app off for everyone | `"enabled": false` |
| Switch it back on | `"enabled": true` (people must turn their alarms on again) |
| Retire old builds only | raise `minVersionCode` above the old build's version code (`versionCode` in `app/build.gradle.kts`) |

How to edit it: open the file on github.com, tap the pencil icon, change the value, tap **Commit changes**.

What happens on a phone that reads "off": every alarm is switched off, tracking stops, and the app shows a
notice with your message instead of its screens.

Good to know:

- GitHub caches the file for up to 5 minutes, so allow that long after editing.
- A phone applies the change the next time it checks: when the app is opened, when tracking starts, or
  within 6 hours if it is already tracking.
- It fails open: a phone with no internet, or if the file is broken, keeps working with its last known
  state. An alarm must still work in a tunnel or in airplane mode.
- Phones keep running a build that never connects to the internet. It cannot be switched off remotely.
- The check sends nothing about the user. GitHub sees the phone's IP address, as for any web request.
