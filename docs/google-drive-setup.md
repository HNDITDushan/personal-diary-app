# Google Drive backup: one-time setup

The app saves its backups in a private app folder in your Google Drive. Before Google lets the app use it,
you register the app once in Google Cloud. It's free.

You need:

- **Package name:** `com.personal.mydiary`
- **SHA-1 of the key the app is signed with** (this computer's debug key):
  `47:E1:59:A8:B3:B5:D9:E4:C0:94:DA:AB:5F:CE:FB:4A:C4:94:01:E4`

## Steps

1. Open <https://console.cloud.google.com> and sign in with the Google account you want the backups in.
2. Create a project (top bar → project picker → **New project**), for example "My Diary". Make sure it is selected.
3. **APIs & Services → Library**: search for **Google Drive API** and press **Enable**.
4. **Google Auth Platform** (or **APIs & Services → OAuth consent screen**) → **Get started**:
   - App name: My Diary. User support email: your email.
   - Audience: **External**.
   - Contact email: your email. Agree and **Create**.
5. **Audience → Test users → Add users**: add your own Gmail address.
6. **Data access → Add or remove scopes**: tick `.../auth/drive.appdata`
   ("See, create, and delete its own configuration data in your Google Drive"), then **Save**.
7. **Clients → Create client**:
   - Application type: **Android**.
   - Package name: `com.personal.mydiary`.
   - SHA-1: the fingerprint above.
   - **Create**. There's no key to copy into the app: Google recognises the app by its package name and SHA-1.

Then in the app: **More → Backup & restore → Sign in with Google and back up**. Pick your account and allow access.

## Good to know

- **Testing mode.** While the app is in "Testing", Google may ask you to sign in again after about a week.
  If the daily backup starts saying "sign in to Google again", open **Audience** and press **Publish app**.
  The app only asks for its own Drive folder, so Google shouldn't need to review it, but it may still show a
  warning screen during sign-in.
- **Signing key.** The SHA-1 belongs to the debug key in `~/.android/debug.keystore` on this computer.
  If you build the app on another computer, copy that file across, or add a second Android client with that
  computer's SHA-1.
- **New phone.** Install the app, open **Backup & restore → Sign in and restore**, sign in with the same account and
  pick a backup.
- The app keeps the newest 7 backups and deletes older ones. Your other Drive files are never touched or visible to the app.
