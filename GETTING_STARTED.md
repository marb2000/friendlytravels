# Friendly Travels: Step-by-Step Setup Guide (Developers & AI Agents)

This runbook takes you from a **brand-new, empty Firebase project** to a fully working **Friendly Travels** Android app with every Firebase AI Logic security layer enforced:

1. **Firebase App Check** (mandatory enforcement + limited-use replay-protected tokens + emulator debug token)
2. **Authenticated-users mode** (`security.auth-only = true` with Anonymous Firebase Auth)
3. **Server Prompt Templates + template-only mode** (`prompts/travel-assistant.prompt` on `gemini-4-hydrogen`, `prompts/travel-tts.prompt` on `gemini-3.8-flash-tts`, and `security.template-only = true`)
4. **Cloud Triggers (`firebase-functions/v2/ai`)** (`enforcePlan` `beforeGenerateContent` 3-free-trip paywall + `recordUsage` `afterGenerateContent` audit trail)
5. **AI Monitoring** (`monitoring.state = true`, 100% sampling for dev/staging)

---

## Quick Runbook for AI Coding Agents

If you are an AI agent configuring this repo against a fresh Firebase project (`$PROJECT_ID`), follow these rules:

- **Non-interactive CLI:** Always pass `--project "$PROJECT_ID" --non-interactive` to `firebase` commands. Never run interactive wizards (`firebase init`).
- **Project-scoped files to replace:** Only **two** files in this repo reference a specific Firebase project:
  1. [`.firebaserc`](.firebaserc) — update `"default"` to `$PROJECT_ID` (via `firebase use "$PROJECT_ID"`).
  2. [`src/android/app/google-services.json`](src/android/app/google-services.json) — overwrite with `firebase apps:sdkconfig ANDROID "$APP_ID"`.
  - There are **zero** hardcoded project IDs in Kotlin or TypeScript source code.
- **Exact deployment order matters:**
  1. Attach Blaze billing → enable APIs → create `(default)` Firestore database → enable Anonymous Auth.
  2. Enable AI Logic providers (`gemini-agent-platform-api` and `gemini-developer-api`).
  3. Deploy Server Prompt Templates (`firebase deploy --only ailogic`), Firestore rules, and Remote Config (`firebase deploy --only firestore:rules,remoteconfig`).
  4. Enable `security.auth-only`, `security.template-only`, `monitoring.state`, and App Check enforcement on `ailogic`.
  5. Install `src/functions` dependencies, run `npm test`, and deploy Cloud Triggers (`firebase deploy --only functions`).
  6. Register the Android app (`com.google.firebase.friendlytravels`), download `google-services.json`, install the debug APK, extract the emulator's `DebugAppCheckProvider` token from Logcat, and register it with `firebase appcheck:debugtokens:create`.
- **Two manual/console steps if CLI org policies block automation:**
  - Linking a Cloud Billing account (Blaze plan) if no `$BILLING_ACCOUNT_ID` is available via CLI.
  - Enabling Anonymous sign-in under **Authentication > Sign-in method** if Identity Platform REST/CLI config is restricted.
- **Verify before finishing:** Every check in [Step 9: End-to-End Verification Checklist](#step-9-end-to-end-verification-checklist) must pass.

---

## Table of Contents

1. [Prerequisites](#prerequisites)
2. [Step 1: Create a Fresh Firebase Project & Enable Blaze Billing](#step-1-create-a-fresh-firebase-project--enable-blaze-billing)
3. [Step 2: Enable APIs, Firestore & Anonymous Authentication](#step-2-enable-apis-firestore--anonymous-authentication)
4. [Step 3: Configure Firebase AI Logic Providers & Security Controls](#step-3-configure-firebase-ai-logic-providers--security-controls)
5. [Step 4: Register Android App & Download `google-services.json`](#step-4-register-android-app--download-google-servicesjson)
6. [Step 5: Deploy Server Prompt Templates, Rules & Remote Config](#step-5-deploy-server-prompt-templates-rules--remote-config)
7. [Step 6: Test & Deploy Cloud Triggers (2nd Gen Cloud Functions)](#step-6-test--deploy-cloud-triggers-2nd-gen-cloud-functions)
8. [Step 7: Build, Install & Register the App Check Debug Token](#step-7-build-install--register-the-app-check-debug-token)
9. [Step 8: Enable App Check Enforcement on AI Logic](#step-8-enable-app-check-enforcement-on-ai-logic)
10. [Step 9: End-to-End Verification Checklist](#step-9-end-to-end-verification-checklist)
11. [Troubleshooting & Known Gotchas](#troubleshooting--known-gotchas)

---

## Prerequisites

Install and verify these tools before starting:

| Tool | Minimum Version | Verify Command |
| :--- | :--- | :--- |
| **Firebase CLI** | `15.27.0+` (must support `ailogic:*` and `appcheck:*`) | `firebase --version` |
| **Node.js & npm** | Node `22+` (matches `runtime: "nodejs22"` in `firebase.json`) | `node --version` |
| **JDK** | JDK `17` or `21` | `java -version` |
| **Android SDK & `adb`** | API 34+ emulator or physical device | `adb devices` |
| **Google Cloud CLI (`gcloud`)** | Latest *(optional — can use Console instead)* | `gcloud --version` |

Sign in to the Firebase CLI:

```bash
firebase login
```

Set a shell variable for your new project ID so every command below can be copied verbatim:

```bash
export PROJECT_ID="my-friendly-travels-12345" # must be globally unique
```

---

## Step 1: Create a Fresh Firebase Project & Enable Blaze Billing

### Option A — Firebase Console (recommended for first-time setup)
1. Open the [Firebase Console](https://console.firebase.google.com/) and click **Create a new Firebase project**.
2. Enter your project ID (`$PROJECT_ID`) and finish creation.
3. Click **Upgrade** (bottom-left) and attach a billing account to enable the **Blaze (pay-as-you-go)** plan.
   - *Required for Firebase AI Logic on the Agent Platform and 2nd Gen Cloud Functions (`enforcePlan`, `recordUsage`, `setPlan`).*

### Option B — CLI
```bash
firebase projects:create "$PROJECT_ID" --display-name "Friendly Travels" --non-interactive

# Attach your billing account (find IDs with: gcloud billing accounts list)
gcloud billing projects link "$PROJECT_ID" --billing-account="$BILLING_ACCOUNT_ID"
```

Bind this local repository to your new project (updates `.firebaserc`):

```bash
firebase use "$PROJECT_ID"
```

---

## Step 2: Enable APIs, Firestore & Anonymous Authentication

### 2.1 Enable required Google Cloud APIs
```bash
gcloud services enable \
  firebasevertexai.googleapis.com \
  generativelanguage.googleapis.com \
  firebaseappcheck.googleapis.com \
  identitytoolkit.googleapis.com \
  firestore.googleapis.com \
  cloudfunctions.googleapis.com \
  cloudbuild.googleapis.com \
  artifactregistry.googleapis.com \
  run.googleapis.com \
  eventarc.googleapis.com \
  --project="$PROJECT_ID"
```

### 2.2 Create the default Cloud Firestore database
`enforcePlan` and `recordUsage` store per-user trip counts and token usage in `usage/{uid}` in the `(default)` Firestore database.

```bash
firebase firestore:databases:create "(default)" \
  --location=nam5 \
  --project="$PROJECT_ID" \
  --non-interactive
```

*(If `(default)` already exists, this command reports that it exists and you can continue.)*

### 2.3 Enable Firebase Authentication (Anonymous sign-in)
Friendly Travels signs users in anonymously on startup in [`MainActivity.kt`](src/android/app/src/main/java/com/google/firebase/friendlytravels/MainActivity.kt) so every AI request carries a verified Firebase Auth UID.

1. Open **Build > Authentication** in the [Firebase Console](https://console.firebase.google.com/project/_/authentication/providers) for `$PROJECT_ID` and click **Get started**.
2. Under **Sign-in method**, click **Anonymous** → toggle **Enable** → click **Save**.
3. *(Optional)* Also enable **Email/Password** if you want to test permanent account upgrades.

---

## Step 3: Configure Firebase AI Logic Providers & Security Controls

Enable both AI Logic model providers (Agent Platform + Gemini Developer API), require Firebase Auth on every call, and turn on AI Monitoring:

```bash
firebase ailogic:config:set providers.gemini-agent-platform-api true --project="$PROJECT_ID"
firebase ailogic:config:set providers.gemini-developer-api true --project="$PROJECT_ID"
firebase ailogic:config:set security.auth-only true --project="$PROJECT_ID"
firebase ailogic:config:set monitoring.state true --project="$PROJECT_ID"
firebase ailogic:config:set monitoring.sample-rate-percentage 100 --project="$PROJECT_ID"
```

*(We enable `security.template-only true` in Step 5 right after deploying the prompt templates.)*

Verify configuration:

```bash
firebase ailogic:config:get --project="$PROJECT_ID"
```

---

## Step 4: Register Android App & Download `google-services.json`

The Android application ID in [`src/android/app/build.gradle.kts`](src/android/app/build.gradle.kts) is `com.google.firebase.friendlytravels`.

```bash
# 1. Register the Android app in your new Firebase project
firebase apps:create ANDROID "Friendly Travels Android" \
  --package-name "com.google.firebase.friendlytravels" \
  --project="$PROJECT_ID" \
  --non-interactive

# 2. Capture the newly created App ID (looks like 1:123456789012:android:abcdef...)
export APP_ID=$(firebase apps:list ANDROID --project="$PROJECT_ID" --json \
  | node -e 'const d = JSON.parse(require("fs").readFileSync(0,"utf8")); const a = d.result.find(x => x.packageName === "com.google.firebase.friendlytravels"); console.log(a ? a.appId : "");')
echo "APP_ID=$APP_ID"

# 3. Download google-services.json directly into the Android app module
firebase apps:sdkconfig ANDROID "$APP_ID" --project="$PROJECT_ID" \
  > src/android/app/google-services.json
```

Verify `src/android/app/google-services.json` contains your `$PROJECT_ID` and `$APP_ID`.

---

## Step 5: Deploy Server Prompt Templates, Rules & Remote Config

Both Server Prompt Templates live in [`prompts/`](prompts/) and are mapped in [`firebase.json`](firebase.json) (`"ailogic": { "templates": "prompts" }`):

- **[`prompts/travel-assistant.prompt`](prompts/travel-assistant.prompt)** — `gemini-4-hydrogen`, enforces a strict JSON output schema (`headline`, `days[]`, `totalEstimatedCostUsd`, `insuranceTip`) and language/formatting rules on the server.
- **[`prompts/travel-tts.prompt`](prompts/travel-tts.prompt)** — `gemini-3.8-flash-tts`, configured with `responseModalities: [AUDIO]` and the `Kore` prebuilt voice so TTS read-aloud works under `template-only` mode.

Deploy templates, Firestore security rules, and Remote Config:

```bash
firebase deploy --only ailogic,firestore:rules,remoteconfig \
  --project="$PROJECT_ID" \
  --non-interactive
```

Confirm both templates are live, then turn on **template-only mode** so raw client prompts are rejected server-side:

```bash
firebase ailogic:templates:list --project="$PROJECT_ID"
firebase ailogic:config:set security.template-only true --project="$PROJECT_ID"
```

---

## Step 6: Test & Deploy Cloud Triggers (2nd Gen Cloud Functions)

The Cloud Functions in [`src/functions/src/index.ts`](src/functions/src/index.ts) enforce the freemium business model server-side:

- `enforcePlan` (`beforeGenerateContent`) — requires an authenticated UID, allows `plan: "paid"` claims unlimited trips, exempts `travel-tts` / `*-tts` read-aloud calls from consuming trip credits, atomically increments `usage/{uid}.trips` in Firestore, and throws `HttpsError("permission-denied", ...)` (`403`) on trip 4+.
- `recordUsage` (`afterGenerateContent`) — logs token counts and writes audit metadata to `usage/{uid}`.
- `setPlan` (`onCall`) — sets custom Auth claims (`plan: "paid"` or `"free"`) and optionally resets `trips` to `0` for testing.

Install dependencies, run the unit test suite (9 tests), and deploy from the **repository root** (`firebase.json` automatically runs `npm run build` via `predeploy`):

```bash
cd src/functions && npm install && npm test && cd ../..
firebase deploy --only functions --project="$PROJECT_ID" --non-interactive
```

> **Org-policy IAM note (if `deploy` or Firestore writes fail with `PERMISSION_DENIED`):** On enterprise/Google Cloud org projects where default Compute Engine service account roles are disabled, grant `roles/cloudbuild.builds.builder` and `roles/datastore.user` (or `roles/editor` for dev) to `<PROJECT_NUMBER>-compute@developer.gserviceaccount.com` in **Cloud Console > IAM**, then re-run `firebase deploy --only functions`.

---

## Step 7: Build, Install & Register the App Check Debug Token

1. Start an Android Emulator (e.g., Pixel API 34+) or connect a physical Android device (`adb devices` should list it as `device`).
2. Run the Android unit tests, build, install, and launch the debug APK:

```bash
cd src/android
./gradlew testDebugUnitTest installDebug
cd ../..
adb shell am start -n com.google.firebase.friendlytravels/.MainActivity
```

3. Debug builds automatically use `DebugAppCheckProviderFactory` (configured in [`FriendlyTravelsApp.kt`](src/android/app/src/main/java/com/google/firebase/friendlytravels/FriendlyTravelsApp.kt)) and print a device-specific UUID to Logcat on first launch. Extract it:

```bash
adb logcat -d | grep -i "DebugAppCheckProvider"
```

Look for a line like:
```text
D DebugAppCheckProvider: Enter this debug secret into the allow list in the Firebase Console for your project: xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx
```

4. Register that debug token on your new Firebase project:

```bash
firebase appcheck:debugtokens:create "<YOUR_DEBUG_TOKEN>" \
  --app "$APP_ID" \
  --display-name "Local Emulator Debug Token" \
  --project="$PROJECT_ID" \
  --non-interactive
```

*(Never commit debug tokens to Git.)*

---

## Step 8: Enable App Check Enforcement on AI Logic

Ensure **App Check** is registered and enforced for **Firebase AI Logic** (mandatory on all Firebase AI Logic projects):

1. Open **Build > App Check > APIs** in the [Firebase Console](https://console.firebase.google.com/project/_/appcheck/products) for `$PROJECT_ID`.
2. Select **Firebase AI Logic** and click **Enforce** (if not already auto-enforced).
3. For production release builds, register **Play Integrity** for your Android app under **App Check > Apps** with your release signing key's SHA-256 fingerprint.

Verify via CLI:

```bash
firebase appcheck:apps:list --project="$PROJECT_ID"
```

---

## Step 9: End-to-End Verification Checklist

Verify every layer works end-to-end on the running emulator:

| # | Check | How to Verify | Expected Result |
| :- | :--- | :--- | :--- |
| 1 | **Cloud Functions unit tests** | `cd src/functions && npm test` | 9/9 tests pass (including `travel-tts` exemption) |
| 2 | **Android build & unit tests** | `cd src/android && ./gradlew testDebugUnitTest assembleDebug` | `BUILD SUCCESSFUL` |
| 3 | **Templates deployed** | `firebase ailogic:templates:list --project="$PROJECT_ID"` | Lists `travel-assistant` (`gemini-4-hydrogen`) and `travel-tts` (`gemini-3.8-flash-tts`) |
| 4 | **Security flags active** | `firebase ailogic:config:get --project="$PROJECT_ID"` | `auth-only: true`, `template-only: true`, `monitoring.state: true` |
| 5 | **Trip 1 (`gemini-4-hydrogen`)** | Tap **✈️ Plan trip** (e.g., Sevilla `$1500`) | Streams/renders a 4-day structured itinerary with budget bar; `firebase functions:log --only enforcePlan` shows `used: 1, remaining: 2` |
| 6 | **Read-Aloud TTS (`gemini-3.8-flash-tts`)** | Tap **🔊 Listen** on the generated itinerary | Button switches `Generating audio…` → `⏹️ Stop` and plays spoken audio; `enforcePlan` logs `"TTS read-aloud allowed without consuming trip quota"` |
| 7 | **Paywall on Trip 4 (`enforcePlan`)** | Plan Trips 2 & 3, then tap **✈️ Plan trip** a 4th time | `enforcePlan` logs `403 PERMISSION_DENIED` (`used: 4`) before reaching Gemini; app displays the **🔒 Free Plan Limit Reached** paywall card |
| 8 | **AI Monitoring traces** | Open **AI Logic > AI monitoring** in Firebase Console | Recent `travel-assistant` and `travel-tts` traces appear with token counts and latency |

---

## Troubleshooting & Known Gotchas

- **Emulator gets `403 App attestation failed`:** You haven't registered the emulator's `DebugAppCheckProvider` UUID yet, or you wiped emulator data (which generates a new UUID). Re-run Step 7.3–7.4 and restart the app.
- **Live Voice / **🌐 Translate** shows `🔒 Blocked by Template-Only Mode`:** Expected when `security.template-only = true`! Firebase AI Logic enforces template-only mode on Live WebSockets as well, and `firebase-ai-18.2.0` does not yet expose a `TemplateLiveGenerativeModel`. To demo `gemini-4-live-translate` or `gemini-3.1-flash-live-preview` live audio on the emulator, temporarily run:
  ```bash
  firebase ailogic:config:set security.template-only false --project="$PROJECT_ID"
  ```
  (Set it back to `true` when finished.)
- **Cloud Triggers (`beforeGenerateContent` / `afterGenerateContent`) and streaming:** `FirebaseAiTripPlannerRepository.kt` intentionally calls `templateModel.generateContent("travel-assistant", ...)` (non-streaming) so `enforcePlan` and `recordUsage` run on every trip. Switching to `generateContentStream` currently bypasses `beforeGenerateContent`.
- **Testing Firebase AI Logic REST endpoints with `curl`:** When calling `firebasevertexai.googleapis.com` directly in automated scripts, pass the Firebase Auth ID token using `Authorization: Firebase <ID_TOKEN>` (not `Bearer`), and exchange debug tokens via `https://content-firebaseappcheck.googleapis.com/v1/projects/<PROJECT_NUMBER>/apps/<APP_ID>:exchangeDebugToken?key=<WEB_API_KEY>`.
- **Resetting your test user's 3-free-trip quota:** Either clear the app's storage (`adb shell pm clear com.google.firebase.friendlytravels` — generates a fresh anonymous UID; note this does not change the App Check debug token unless you uninstall) or delete `usage/<uid>` in Firestore Console.

---

## Quick Reference: CLI Commands

| Action | Command |
| :--- | :--- |
| **Select Firebase project** | `firebase use <PROJECT_ID>` |
| **Deploy Server Prompt Templates (`prompts/`)** | `firebase deploy --only ailogic` |
| **List deployed templates** | `firebase ailogic:templates:list` |
| **Enable Auth-Only & Template-Only** | `firebase ailogic:config:set security.auth-only true && firebase ailogic:config:set security.template-only true` |
| **Deploy Cloud Triggers** | `firebase deploy --only functions` |
| **Tail `enforcePlan` logs** | `firebase functions:log --only enforcePlan -n 10` |
| **Deploy Firestore Rules & Remote Config** | `firebase deploy --only firestore:rules,remoteconfig` |
| **Register App Check Debug Token** | `firebase appcheck:debugtokens:create <TOKEN> --app <APP_ID>` |
| **Run Functions Unit Tests** | `cd src/functions && npm test` |
| **Build & Install Android App** | `cd src/android && ./gradlew installDebug` |
