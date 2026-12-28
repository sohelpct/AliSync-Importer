# AliSync Importer — Android Companion App (v1.2.1)

Browse AliExpress right on your Android phone. Whenever you open a product page, the **Import Draft** button appears automatically. Tapping it captures the title, gallery, **all variants**, prices, specifications, Shadow DOM description, brand, and category, sends everything securely to **https://bloominggo.com**, saves it as a **WooCommerce Draft**, downloads images, and runs your AI SEO rewrite.

## 1. Update WordPress plugin first
Upload **woo-aliexpress-importer-1.2.1.zip** in WordPress Admin -> Plugins -> Add New -> Upload Plugin, and replace the older version.

## 2. Create a WordPress Application Password
1. In WordPress Admin, open **Users -> Profile -> Application Passwords**.
2. Type `AliSync Mobile` and click **Add New Application Password**.
3. Copy the generated password (you will paste it inside the Android app settings).

## 3. Build the installable APK (2 easy options)

### Option A — No Android Studio needed (GitHub Actions, ~3 min)
1. Create a **private** GitHub repository and upload all files from this ZIP (make sure `.github/workflows/build-apk.yml` is included).
2. Open the repository's **Actions** tab -> select **Build Android APK**.
3. Once it turns green, download **AliSync-Importer-APK** and install `app-debug.apk` on your Android phone.

### Option B — Android Studio
1. Open this unzipped folder in Android Studio.
2. Wait for Gradle sync to finish, then click **Build -> Build Bundle(s) / APK(s) -> Build APK(s)**.
3. Transfer `app/build/outputs/apk/debug/app-debug.apk` to your phone and install it.

## 4. Connect the app to https://bloominggo.com
1. Open **AliSync Importer** on your phone and tap the **gear icon**.
2. Confirm Site URL is `https://bloominggo.com`, enter your WordPress username and Application Password, tap **Test connection**, then **Save**.
3. Browse AliExpress (sign in once if prompted), tap any product, and tap **Import Draft**.

## Security Notes
- Uses **HTTPS only** (`usesCleartextTraffic="false"`).
- WordPress Application Password is stored encrypted using **Android Keystore (EncryptedSharedPreferences)**.
- No credentials or API keys are hardcoded in the app.
- The JavaScript capture bridge only runs after you explicitly tap **Import Draft** on an AliExpress product page.
