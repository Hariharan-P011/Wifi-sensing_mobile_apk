# Cloud setup (optional)

The app builds, tests and runs without any of this. Cloud is a separate build flavour: the default **offline** flavour has no Firebase code and sends nothing online (INTERNET kept only for the local router test) (Settings says "Cloud not available in this build"); the **cloud** flavour has it, and without `app/src/cloud/google-services.json` its Settings says "Cloud not set up in this build". Do these steps once to switch the cloud on for your own builds.

## 1. Create the Firebase project
1. Go to https://console.firebase.google.com and create a project. Turn Google Analytics **off** (the app has no analytics).
2. Add an **Android app** to the project. Package name: the `applicationId` in `app/build.gradle.kts` (currently `com.example.wifisensemobile`; change it first if you pick a real one). Skip the other wizard steps.
3. Download `google-services.json` and put it in `app/src/cloud/` (it is gitignored; never commit it). It is read only by the cloud flavour; the offline flavour never contains it.

## 2. Turn on the services
- **Authentication** -> Sign-in method -> enable **Email/Password** (leave "Email link" off).
- **Authentication** -> Sign-in method -> enable **Google** (set the support email). This is only needed for the "Sign in with Google" button; email + password works without it. See step 2b.
- **Firestore Database** -> create a database (production mode, any region).
- **Storage** -> get started (production mode, same region). Storage needs the Blaze (pay-as-you-go) plan on new projects; usage for a few surveys is far inside the free quota. Set a budget alert.

## 2b. Google sign-in (optional, cloud flavour only)
"Sign in with Google" uses Android's Credential Manager and exchanges the Google ID token for a Firebase login. It needs three things, in this order:
1. **Register the SHA-1 of the key that signs the build.** Firebase console -> Project settings -> your Android app -> Add fingerprint. For the debug key: `keytool -list -v -keystore %USERPROFILE%\.android\debug.keystore -alias androiddebugkey -storepass android -keypass android` (macOS/Linux: `~/.android/debug.keystore`). A release build has its own key, so add that SHA-1 too (and, if the app is on Google Play with Play App Signing, the SHA-1 Play shows under Release -> App integrity).
2. **Enable the Google provider** (step 2 above). This creates the *web* OAuth client that the app needs.
3. **Download `google-services.json` again after steps 1 and 2** and replace `app/src/cloud/google-services.json`. The file now contains an `oauth_client` of type 3 (web client); the build turns it into the string `default_web_client_id`, which the app reads at run time.
Rebuild (`assembleCloudDebug`) and install. Without that web client id the button shows "Google sign-in is not set up in this build..." and nothing else happens; the build still compiles without any of it.

Notes: a Google account that uses the same email as an existing email + password account is the same Firebase user only if the console setting "One account per email address" (the default) merges them; if sign-in says the account exists with another method, sign in with that method. Cloud data stays locked by the recovery passphrase whichever way you sign in. A Google user confirms "Delete cloud data and account" with the Google account sheet instead of a password. The phone needs a Google account and Google Play services.

## 3. Deploy the rules
From the repo root, create a local `firebase.json` (gitignored is not needed, it holds no secret; commit it if you like):
```
{ "firestore": { "rules": "firestore.rules" }, "storage": { "rules": "storage.rules" } }
```
Then (no global install; `npx` fetches the tool temporarily):
```
npx firebase-tools login
npx firebase-tools deploy --only firestore:rules,storage --project <your-project-id>
```
Rules in the repo: `firestore.rules` (users read/write only `users/{uid}/...`, metadata fields limited to updatedAt, deleted, size) and `storage.rules` (own `surveys/` and `misc/` objects only; the wrapped key `misc/key` is create-only, never overwritten; `shared/{id}` readable by anyone who knows the id, no listing, 6 MiB limit, everything else denied).

## 4. Build and test
`./gradlew.bat assembleCloudDebug` now applies the google-services plugin automatically because the file exists (`assembleOfflineDebug` builds the app without any of this). Install on two phones, then check:
1. Settings -> Cloud backup & sync: shows the sign-in form (not "not set up").
2. Create an account, set a recovery passphrase, tap **Sync now**: the Firebase console shows documents under `users/<uid>/surveys` with only ids, timestamps and sizes, and Storage objects that are unreadable binary.
3. Second phone: sign in, enter the same passphrase, **Sync now**: the surveys appear.
4. Results -> **Share link**: copy the link, open it on another phone with the app: read-only view.
5. Edit the survey on one phone, sync both: the newer edit wins. Delete it on one: it disappears on the other after a sync.
6. **Delete cloud data and account**: the console shows no user, no documents, no Storage objects.

## Notes
- Losing the recovery passphrase means the cloud data cannot be read by anyone, including you. There is no reset.
- The share link's key is after the `#` and is never sent to the server. Anyone with the whole link can read that one survey.
- Sign-in: email + password, and Google (extra console setup, step 2b).
