# Cloud setup (optional)

The app builds, tests and runs without any of this. Cloud is a separate build flavour: the default **offline** flavour has no Firebase code and no internet permission (Settings says "Cloud not available in this build"); the **cloud** flavour has it, and without `app/src/cloud/google-services.json` its Settings says "Cloud not set up in this build". Do these steps once to switch the cloud on for your own builds.

## 1. Create the Firebase project
1. Go to https://console.firebase.google.com and create a project. Turn Google Analytics **off** (the app has no analytics).
2. Add an **Android app** to the project. Package name: the `applicationId` in `app/build.gradle.kts` (currently `com.example.wifisensemobile`; change it first if you pick a real one). Skip the other wizard steps.
3. Download `google-services.json` and put it in `app/src/cloud/` (it is gitignored; never commit it). It is read only by the cloud flavour; the offline flavour never contains it.

## 2. Turn on the services
- **Authentication** -> Sign-in method -> enable **Email/Password** (leave "Email link" off). No other console setting is needed.
- **Firestore Database** -> create a database (production mode, any region).
- **Storage** -> get started (production mode, same region). Storage needs the Blaze (pay-as-you-go) plan on new projects; usage for a few surveys is far inside the free quota. Set a budget alert.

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
Rules in the repo: `firestore.rules` (users read/write only `users/{uid}/...`, metadata fields limited to updatedAt, deleted, size) and `storage.rules` (own folder only; `shared/{id}` readable by anyone who knows the id, no listing, 6 MiB limit, everything else denied).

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
- Sign-in choice: email + password. Google sign-in needs an SHA-1 fingerprint and a web client id configured in the console, which email/password does not.
