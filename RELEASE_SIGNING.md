# Open2Loader — Signed Release Guide (Uptodown & Google Play)

Android phones reject unsigned apps, and app stores like **Uptodown** and **Google Play** require your app to be signed with your own private certificate (**keystore**) so users can install it and safely receive future updates.

This project is already configured to build signed releases on your computer without storing any private keys or passwords inside GitHub.

> **IMPORTANT — Keep Your Keystore Safe Forever**
> Never share your `.jks` keystore file, never upload it to GitHub, and keep a backup copy in a password manager or encrypted drive. Every future update on Uptodown and Google Play must be signed with the exact same key.

---

## Before You Build a Public Release

1. **Replace AdMob Test IDs with Your Real AdMob IDs**
   Open `app/src/main/res/values/strings.xml` and replace the two test values with your real IDs from your AdMob account:
   - `admob_app_id` (currently `ca-app-pub-3940256099942544~3347511713`)
   - `admob_interstitial_unit_id` (currently `ca-app-pub-3940256099942544/1033173712`)
2. **Bump Version Numbers for Each Update**
   In `app/build.gradle.kts`, increment `versionCode` by `1` (e.g. `1` -> `2`) and update `versionName` (e.g. `"1.0"` -> `"1.1"`) before every new Uptodown or Google Play release.

---

## Step 1: Create Your Private Signing Key (`my-upload-key.jks`) — One Time Only

Pick **either** the visual Android Studio option or the command-line option.

### Option A — Android Studio (Easiest)

1. Open the exported project folder in **Android Studio**.
2. Click **Build → Generate Signed App Bundle or APK…** in the top menu.
3. Choose **APK** (for Uptodown) or **Android App Bundle** (for Google Play), then click **Next**.
4. Under **Key store path**, click **Create new…**:
   - Save the file outside Git or as `my-upload-key.jks` in the project root (`.gitignore` already ignores `*.jks` files).
   - Set **Alias** to `upload`.
   - Choose strong **Key store** and **Key** passwords and save them in your password manager.
   - Set **Validity (years)** to at least `25`.
   - Enter your name or organization under **Certificate**.
5. Click **OK → Next → release → Create**.

### Option B — Command Line (`keytool`)

Run this once in your project folder (replace the passwords and `CN=` name with your own):

```bash
keytool -genkey -v \
  -keystore my-upload-key.jks \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias upload
```

`keytool` will prompt you to enter a keystore password and confirm your certificate details.

---

## Step 2: Build Your Signed App

### For Uptodown (Signed `.apk`)

**Android Studio:** Choose **APK** in **Build → Generate Signed App Bundle or APK…** and select the `release` build variant.

**Command line (macOS / Linux):**
```bash
export STORE_PASSWORD="your-keystore-password"
export KEY_PASSWORD="your-key-password"
./gradlew :app:assembleRelease
```

**Command line (Windows PowerShell):**
```powershell
$env:STORE_PASSWORD="your-keystore-password"
$env:KEY_PASSWORD="your-key-password"
.\gradlew.bat :app:assembleRelease
```

Your signed APK will be created at:
`app/build/outputs/apk/release/app-release.apk`

Install and test `app-release.apk` on your Android phone (verify USB OTG formatting, OPL folder creation, game transfer, box art download, and ads) before uploading it to Uptodown.

---

### For Google Play (Signed `.aab`)

Use the **exact same keystore** (`my-upload-key.jks`, alias `upload`):

**Android Studio:** Choose **Android App Bundle** in **Build → Generate Signed App Bundle or APK…**.

**Command line (macOS / Linux):**
```bash
export STORE_PASSWORD="your-keystore-password"
export KEY_PASSWORD="your-key-password"
./gradlew :app:bundleRelease
```

Your signed bundle will be created at:
`app/build/outputs/bundle/release/app-release.aab`

Upload `app-release.aab` in Google Play Console (Play App Signing will enroll your upload key on your first release).

---

## Optional: Verify Your APK Signature

If you have Android Build Tools installed, you can verify that your APK is properly signed before uploading:

```bash
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```
