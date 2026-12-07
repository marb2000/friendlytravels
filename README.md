# Friendly Travels: Layered Security for Firebase AI Logic

Companion sample for the Firebase Blog series **"The Anatomy of a Secure AI App: Layered Defense with Firebase AI Logic"** — one Android app secured layer by layer with **Firebase App Check** (mandatory enforcement + limited-use replay-protected tokens), **Authenticated-users mode**, **Server Prompt Templates + template-only mode**, **Cloud Triggers**, **AI monitoring**, and **quotas & budgets**.

👉 **Looking for a full walkthrough?** See the [Step-by-Step Setup Guide](GETTING_STARTED.md) for complete instructions from Firebase project creation and billing through CLI deployment and running on an Android emulator.

---

## Repository Layout

| Path | Description |
| :--- | :--- |
| [`prompts/`](prompts/) | **Server Prompt Templates** tracked in source control and deployed via `firebase deploy --only ailogic`:<br>• [`travel-assistant.prompt`](prompts/travel-assistant.prompt) — `gemini-4-hydrogen` structured JSON itinerary planner<br>• [`travel-tts.prompt`](prompts/travel-tts.prompt) — `gemini-3.8-flash-tts` native audio read-aloud (`Kore` voice) |
| [`src/android/`](src/android/) | **Friendly Travels** Android app (Kotlin 2.4, Jetpack Compose, Firebase Android BoM `35.2.0` / `firebase-ai` `18.2.0`) featuring Gemini 4 Hydrogen planning, Gemini 3.8 Flash TTS read-aloud, Gemini 4 Live Translate (`gemini-4-live-translate`), on-device fallback, and the server-enforced Pro paywall UI. |
| [`src/functions/`](src/functions/) | 2nd Gen Cloud Functions (`firebase-functions/v2/ai`):<br>• `enforcePlan` (`beforeGenerateContent`) — allows 3 free trips per UID (exempting `travel-tts`), blocks trip 4+ with `403 PERMISSION_DENIED`, unlimited for `plan: "paid"` claims<br>• `recordUsage` (`afterGenerateContent`) — logs token counts and writes audit metadata to Firestore `usage/{uid}`<br>• `setPlan` (`onCall`) — toggles `plan: "paid"` / `"free"` custom claims for testing |
| [`firebase.json`](firebase.json) | Wires `ailogic.templates` (`prompts/`), `functions` (`src/functions/` with TypeScript `predeploy`), `firestore.rules`, and `remote_config.json`. |
| [`remote_config.json`](remote_config.json) | Firebase Remote Config template for model names (`gemini-4-hydrogen`, `gemini-3.8-flash-tts`, `gemini-4-live-translate`, `gemini-3.1-flash-live-preview`), backend selection, and feature flags. |
| [`firestore.rules`](firestore.rules) | Least-privilege security rules allowing authenticated users to read only their own `usage/{uid}` document (server-only writes). |

---

## Quick Start

### 1. Deploy Server Prompt Templates, Rules, Remote Config & Cloud Triggers

```bash
firebase use <YOUR_PROJECT_ID>

# Deploy Server Prompt Templates from prompts/ (travel-assistant + travel-tts)
firebase deploy --only ailogic

# Deploy Firestore security rules & Remote Config template
firebase deploy --only firestore:rules,remoteconfig

# Install deps, run unit tests, and deploy Cloud Triggers (enforcePlan, recordUsage, setPlan)
cd src/functions && npm install && npm test && cd ../..
firebase deploy --only functions
```

### 2. Enable Layered AI Logic Security Controls

```bash
# Require Firebase Auth UID on every AI call
firebase ailogic:config:set security.auth-only true

# Block raw client prompts — only deployed server templates in prompts/ are accepted
firebase ailogic:config:set security.template-only true

# Enable AI monitoring traces (100% sampling for dev/staging)
firebase ailogic:config:set monitoring.state true
firebase ailogic:config:set monitoring.sample-rate-percentage 100
```

> **Note on Live API & Template-Only Mode:** With `security.template-only = true`, Firebase AI Logic rejects direct client `liveModel(...)` WebSocket connections (`gemini-4-live-translate` / `gemini-3.1-flash-live-preview`) because only named server templates are permitted. The app surfaces this clearly (`🔒 Blocked by Template-Only Mode`). To test interactive Live audio WebSockets locally, temporarily set `firebase ailogic:config:set security.template-only false`.

### 3. Build & Run the Android App

```bash
cd src/android
./gradlew installDebug
```

First launch on an emulator prints an App Check debug token in Logcat (`DebugAppCheckProvider`). Register it once so App Check accepts emulator requests:

```bash
firebase appcheck:debugtokens:create <DEBUG_TOKEN> --app <YOUR_ANDROID_APP_ID>
```
